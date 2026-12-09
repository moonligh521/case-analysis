package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeWorkClass;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.result.ResultsStageBudget;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * 并行执行成果分片：并发受 {@link ResultsStageBudget} permit 约束；单片失败重试一次。
 * <p>若失败均为预算耗尽且已有过半成功片，返回成功片（由合并器产出降级意见），避免整节点因末片排队失败而清零。
 * <p>分片线程必须继承调用方 {@link StageDeadline}，否则 LLM 会落到默认 300s 超时拖垮墙钟。
 */
@Component
public class ResultShardRunner {

    @FunctionalInterface
    public interface ShardWorker {
        String call(ResultShard shard) throws Exception;
    }

    public List<ShardResult> run(
            List<ResultShard> shards,
            ResultsStageBudget stageBudget,
            AnalysisRunBudget runBudget,
            ShardWorker worker) {
        return run(shards, stageBudget, runBudget, worker, raw ->
                ShardResult.ok("", raw == null ? "" : raw, List.of(), Map.of(), 1));
    }

    public List<ShardResult> run(
            List<ResultShard> shards,
            ResultsStageBudget stageBudget,
            AnalysisRunBudget runBudget,
            ShardWorker worker,
            Function<String, ShardResult> parser) {
        if (shards == null || shards.isEmpty()) {
            return List.of();
        }
        if (worker == null) {
            throw new IllegalArgumentException("shard worker required");
        }
        ResultsStageBudget budget = stageBudget == null
                ? ResultsStageBudget.forShardFanOut(Math.min(3, shards.size()), 60_000L)
                : stageBudget;
        if (runBudget != null && !runBudget.allowStart(NodeWorkClass.LONG) && !runBudget.allowStart(NodeWorkClass.SHORT)) {
            throw new IllegalStateException("P08_SHARD_BLOCKED_BUDGET");
        }

        StageDeadline inheritedDeadline = StageDeadlineContext.current();
        int poolSize = Math.max(1, Math.min(budget.maxConcurrent(), shards.size()));
        ExecutorService pool = Executors.newFixedThreadPool(poolSize);
        try {
            List<CompletableFuture<ShardResult>> futures = new ArrayList<>();
            for (ResultShard shard : shards) {
                futures.add(CompletableFuture.supplyAsync(
                        () -> {
                            StageDeadlineContext.bind(inheritedDeadline);
                            try {
                                return executeOne(shard, budget, runBudget, worker, parser);
                            } finally {
                                StageDeadlineContext.clear();
                            }
                        },
                        pool));
            }
            List<ShardResult> ok = new ArrayList<>();
            List<ShardResult> failed = new ArrayList<>();
            for (CompletableFuture<ShardResult> future : futures) {
                try {
                    ShardResult result = future.join();
                    if (result == null || !result.success()) {
                        failed.add(result == null
                                ? ShardResult.failed("unknown", "null shard result", 1)
                                : result);
                    } else {
                        ok.add(result);
                    }
                } catch (CompletionException ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    throw new IllegalStateException(
                            "RESULT_SHARD_FAILED: " + cause.getMessage(), cause);
                }
            }
            if (failed.isEmpty()) {
                return List.copyOf(ok);
            }
            boolean onlyBudget = failed.stream().allMatch(r -> isBudgetExhausted(r.errorMessage()));
            int minKeep = Math.max(1, (shards.size() + 1) / 2);
            if (onlyBudget && ok.size() >= minKeep) {
                return List.copyOf(ok);
            }
            String msg = failed.get(0).errorMessage();
            throw new IllegalStateException("RESULT_SHARD_FAILED: " + msg);
        } finally {
            pool.shutdownNow();
        }
    }

    private static boolean isBudgetExhausted(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String m = message.toUpperCase();
        return m.contains("RESULTS_STAGE_BUDGET_EXHAUSTED")
                || m.contains("ANALYSIS_BUDGET_EXHAUSTED")
                || m.contains("P08_SHARD_BLOCKED_BUDGET")
                || m.contains("STAGE_DEADLINE")
                || m.contains("MODEL_CALL_TIMEOUT")
                || m.contains("DEADLINEEXCEEDED")
                || m.contains("GENERATION");
    }

    private static ShardResult executeOne(
            ResultShard shard,
            ResultsStageBudget budget,
            AnalysisRunBudget runBudget,
            ShardWorker worker,
            Function<String, ShardResult> parser) {
        Exception last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (runBudget != null && runBudget.remainingMs() <= 0L) {
                return ShardResult.failed(shard.shardId(), "ANALYSIS_BUDGET_EXHAUSTED", attempt);
            }
            try {
                String raw = budget.withPermit(() -> worker.call(shard));
                ShardResult parsed = parser.apply(raw == null ? "" : raw);
                if (parsed == null) {
                    return ShardResult.ok(shard.shardId(), raw, List.of(), shard.conditionStatuses(), attempt);
                }
                if (!parsed.success()) {
                    last = new IllegalStateException(parsed.errorMessage());
                    continue;
                }
                return new ShardResult(
                        shard.shardId(),
                        true,
                        parsed.rawJson().isBlank() ? (raw == null ? "" : raw) : parsed.rawJson(),
                        parsed.sections().isEmpty() ? List.of() : parsed.sections(),
                        parsed.existingEvidence(),
                        parsed.toCollectEvidence(),
                        parsed.conditionStatuses().isEmpty()
                                ? shard.conditionStatuses()
                                : parsed.conditionStatuses(),
                        "",
                        attempt);
            } catch (Exception ex) {
                last = ex;
            }
        }
        return ShardResult.failed(
                shard.shardId(),
                last == null ? "unknown shard failure" : last.getMessage(),
                2);
    }
}
