package com.moonligh.caseanalysis.service.caseanalysis.agent;

import com.moonligh.caseanalysis.common.model.AiModelGateway;
import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallRequest;
import com.moonligh.caseanalysis.common.model.ModelCallResult;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.common.skills.PromptResolveCommand;
import com.moonligh.caseanalysis.common.skills.PromptResolver;
import com.moonligh.caseanalysis.common.skills.PromptSnapshot;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.extend.P10ModelPolicy;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.P05ModelPolicy;
import com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline;
import com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 案情分析 LLM 调用：Prompt 中台 system + 后台生效模型（可与 Prompt 独立切换）。
 * 实际模型调用走 {@link AiModelGateway}；本类只负责 Prompt 拼装、预算与日志。
 * <p>P05* / P10：首包超时后取消主调用，再对已配置等价模型做<strong>单次</strong> failover（禁止双发）。
 */
@Component
@RequiredArgsConstructor
public class CaseAnalysisLlmRunner {

    private final CaseAnalysisPromptCatalog promptCatalog;
    private final CaseAnalysisModelCatalog modelCatalog;
    private final CaseAnalysisPromptBudgetGuard promptBudgetGuard;
    private final AiModelGateway aiModelGateway;
    private final PromptResolver promptResolver;
    @Autowired(required = false)
    private P05ModelPolicy p05ModelPolicy;
    @Autowired(required = false)
    private P10ModelPolicy p10ModelPolicy;
    @Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope executionTraceScope;

    public String call(
            String nodeCode, String causeCode, String causeName, String userPayload, Object... toolObjects) {
        return call(nodeCode, causeCode, causeName, userPayload, ModelCallOptions.defaults(), List.of(), toolObjects);
    }

    public String call(
            String nodeCode, String causeCode, String causeName, String userPayload,
            ModelCallOptions options, Object... toolObjects) {
        return call(nodeCode, causeCode, causeName, userPayload, options, List.of(), toolObjects);
    }

    public String call(
            String nodeCode, String causeCode, String causeName, String userPayload,
            List<String> overlayWorkflows, Object... toolObjects) {
        return call(nodeCode, causeCode, causeName, userPayload, ModelCallOptions.defaults(), overlayWorkflows, toolObjects);
    }

    public String call(
            String nodeCode, String causeCode, String causeName, String userPayload,
            ModelCallOptions options, List<String> overlayWorkflows, Object... toolObjects) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("案情分析 LLM 入参不能为空");
        }
        boolean hasTools = toolObjects != null && toolObjects.length > 0;
        String model = modelCatalog.currentModelLabel();
        long t0 = System.currentTimeMillis();
        try {
            PromptSnapshot snapshot = promptResolver.resolve(new PromptResolveCommand(
                    LlmUsageScope.current().sessionId(),
                    "case_analysis",
                    nodeCode,
                    causeCode,
                    causeName,
                    overlayWorkflows));
            String system = snapshot.systemPrompt();
            String schemaJson = "";
            boolean retry = userPayload.contains("【JSON格式重试】");
            var budget = promptBudgetGuard.check(
                    nodeCode, system, schemaJson, userPayload,
                    hasTools ? toolObjects.length : 0, retry);
            CaseAnalysisInvocationLog.stage(
                    nodeCode, "最终上下文预算", "budget=" + budget.detail());
            if (!budget.approved()) {
                throw new IllegalStateException("节点最终模型请求超预算：" + budget.detail()
                        + "；请由节点上下文编译器缩小事实切片，禁止直接截断 JSON。");
            }
            CaseAnalysisInvocationLog.llmStart(
                    nodeCode, model, causeCode, userPayload.length(), userPayload, hasTools);
            String configuredName = modelCatalog.currentModelName();
            String modelName = StringUtils.hasText(configuredName) ? configuredName : "";
            ModelCallOptions base = options == null ? ModelCallOptions.defaults() : options;
            Long modelId = promptCatalog.modelId(nodeCode, causeCode, causeName);
            List<Object> tools = hasTools ? Arrays.asList(toolObjects) : List.of();
            String sessionId = LlmUsageScope.current().sessionId();

            ModelCallResult result = executionTraceScope == null
                    ? invokeWithOptionalFailover(
                            nodeCode, modelId, modelName, system, userPayload, sessionId, tools, base)
                    : executionTraceScope.inSpan(
                            com.moonligh.caseanalysis.analysis.execution.ExecutionSpanCatalog.EXECUTE,
                            () -> invokeWithOptionalFailover(
                                    nodeCode, modelId, modelName, system, userPayload, sessionId, tools, base));

            NodeRunTimingContext.Binding timing = NodeRunTimingContext.current();
            if (timing != null) {
                CaseAnalysisNodeRunSupport.markFirstToken(timing.doc(), timing.runId());
                CaseAnalysisNodeRunSupport.recordModelUsage(
                        timing.doc(),
                        timing.runId(),
                        StringUtils.hasText(result.model()) ? result.model() : modelName,
                        result.promptTokens() > 0 ? result.promptTokens() : null,
                        result.completionTokens() > 0 ? result.completionTokens() : null,
                        null);
            }
            String content = result.content();
            CaseAnalysisInvocationLog.llmComplete(nodeCode, System.currentTimeMillis() - t0, content.length(), content);
            return content;
        } catch (ModelCallTimeoutException e) {
            CaseAnalysisInvocationLog.llmFailed(nodeCode, System.currentTimeMillis() - t0, e);
            throw e;
        } catch (RuntimeException e) {
            CaseAnalysisInvocationLog.llmFailed(nodeCode, System.currentTimeMillis() - t0, e);
            throw e;
        } catch (Exception e) {
            CaseAnalysisInvocationLog.llmFailed(nodeCode, System.currentTimeMillis() - t0, e);
            throw new IllegalStateException("案情分析 LLM 调用失败：" + e.getMessage(), e);
        }
    }

    private ModelCallResult invokeWithOptionalFailover(
            String nodeCode,
            Long modelId,
            String primaryModel,
            String system,
            String userPayload,
            String sessionId,
            List<Object> tools,
            ModelCallOptions base) {
        StageDeadline deadline = StageDeadlineContext.current();
        if (deadline != null && deadline.remainingTotalMs() <= 0L) {
            throw new com.moonligh.caseanalysis.service.caseanalysis.slo.DeadlineExceededException(
                    "GENERATION", deadline.stageRunId());
        }
        // 排队预算只约束「阶段尚未真正开始生成」；同阶段后续批/次调用只受 total/generation 约束
        if (deadline != null && deadline.elapsedMs() <= Math.min(deadline.queueBudgetMs(), deadline.totalBudgetMs())) {
            deadline.assertQueueOk();
        }
        String cancelKey = StringUtils.hasText(base.cancellationKey())
                ? base.cancellationKey()
                : (sessionId == null ? nodeCode : sessionId + ":" + nodeCode);
        boolean p05 = nodeCode != null && nodeCode.startsWith("P05");
        boolean p10 = "P10".equals(nodeCode);
        boolean canFailover = (p05 && canFailover(p05ModelPolicy, primaryModel))
                || (p10 && canFailover(p10ModelPolicy, primaryModel));
        long firstTokenMs = p10
                ? (p10ModelPolicy == null ? 20_000L : Math.max(1_000L, p10ModelPolicy.getFirstTokenTimeoutMs()))
                : (p05ModelPolicy == null ? 10_000L : Math.max(1_000L, p05ModelPolicy.getFirstTokenTimeoutMs()));
        String failoverModelName = p10
                ? (p10ModelPolicy == null ? "" : safe(p10ModelPolicy.getFailoverModel()))
                : (p05ModelPolicy == null ? "" : safe(p05ModelPolicy.getFailoverModel()));

        Duration primaryTimeout = base.timeout();
        if (deadline != null) {
            long remGen = deadline.remainingGenerationMs();
            if (canFailover) {
                long remFt = Math.min(firstTokenMs, Math.max(1L, remGen));
                primaryTimeout = Duration.ofMillis(remFt);
            } else {
                primaryTimeout = Duration.ofMillis(Math.max(1_000L, remGen));
            }
        } else if (canFailover) {
            primaryTimeout = Duration.ofMillis(Math.min(firstTokenMs, Math.max(1_000L, base.timeout().toMillis())));
        }

        NodeRunTimingContext.Binding timing = NodeRunTimingContext.current();
        if (timing != null) {
            CaseAnalysisNodeRunSupport.markRequestSent(timing.doc(), timing.runId());
        }

        ModelCallOptions primaryOpts = ModelCallOptions.of(primaryTimeout, cancelKey);
        CaseAnalysisInvocationLog.stage(
                nodeCode,
                "LLM调用超时预算",
                "configuredTimeoutMs=" + primaryOpts.timeout().toMillis()
                        + " cancellationKey=" + primaryOpts.cancellationKey()
                        + " failoverEligible=" + canFailover);

        AtomicBoolean failoverUsed = new AtomicBoolean(false);
        try {
            return aiModelGateway.call(
                    ModelCallRequest.text(nodeCode, modelId, primaryModel, system, userPayload, sessionId, tools),
                    primaryOpts);
        } catch (ModelCallTimeoutException primaryTimeoutEx) {
            if (!canFailover || failoverUsed.get() || !StringUtils.hasText(failoverModelName)) {
                if (timing != null) {
                    CaseAnalysisNodeRunSupport.recordModelUsage(
                            timing.doc(), timing.runId(), primaryModel, null, null, "FIRST_TOKEN");
                }
                throw primaryTimeoutEx;
            }
            failoverUsed.set(true);
            String failoverModel = failoverModelName.trim();
            if (timing != null) {
                CaseAnalysisNodeRunSupport.recordModelUsage(
                        timing.doc(), timing.runId(), primaryModel, null, null, "FIRST_TOKEN");
                CaseAnalysisNodeRunSupport.mergeMeta(timing.doc(), timing.runId(), java.util.Map.of(
                        "failoverFrom", primaryModel,
                        "failoverTo", failoverModel,
                        "failoverReason", "FIRST_TOKEN_TIMEOUT"));
            }
            // 主调用已由 gateway abort；此处单次转发，禁止并发双发
            long remMs = deadline == null
                    ? Math.max(1_000L, base.timeout().toMillis())
                    : Math.max(0L, deadline.remainingGenerationMs());
            // 剩余生成预算过小则不再启动 doomed failover（避免 timeoutMs≈5s 假超时）
            long minFailoverMs = p10 ? 15_000L : 25_000L;
            if (remMs < minFailoverMs) {
                CaseAnalysisInvocationLog.stage(
                        nodeCode,
                        p10 ? "P10跳过failover" : "P05跳过failover",
                        "remainingGenerationMs=" + remMs + " < minFailoverMs=" + minFailoverMs);
                if (timing != null) {
                    CaseAnalysisNodeRunSupport.recordModelUsage(
                            timing.doc(), timing.runId(), primaryModel, null, null, "FIRST_TOKEN");
                }
                throw primaryTimeoutEx;
            }
            ModelCallOptions failoverOpts = ModelCallOptions.of(Duration.ofMillis(remMs), cancelKey + ":FAILOVER");
            CaseAnalysisInvocationLog.stage(
                    nodeCode,
                    p10 ? "P10等价端点failover" : "P05等价端点failover",
                    "from=" + primaryModel + " to=" + failoverModel + " timeoutMs=" + remMs);
            if (timing != null) {
                CaseAnalysisNodeRunSupport.markRequestSent(timing.doc(), timing.runId());
            }
            try {
                return aiModelGateway.call(
                        ModelCallRequest.text(
                                nodeCode, modelId, failoverModel, system, userPayload, sessionId, tools),
                        failoverOpts);
            } catch (ModelCallTimeoutException failoverTimeout) {
                if (timing != null) {
                    CaseAnalysisNodeRunSupport.recordModelUsage(
                            timing.doc(), timing.runId(), failoverModel, null, null, "GENERATION");
                }
                throw failoverTimeout;
            }
        }
    }

    static boolean canFailover(P05ModelPolicy policy, String primaryModel) {
        if (policy == null || !policy.isFailoverEnabled()) {
            return false;
        }
        String failover = policy.getFailoverModel();
        if (!StringUtils.hasText(failover)) {
            return false;
        }
        return primaryModel == null || !failover.trim().equalsIgnoreCase(primaryModel.trim());
    }

    static boolean canFailover(P10ModelPolicy policy, String primaryModel) {
        if (policy == null || !policy.isFailoverEnabled()) {
            return false;
        }
        String failover = policy.getFailoverModel();
        if (!StringUtils.hasText(failover)) {
            return false;
        }
        return primaryModel == null || !failover.trim().equalsIgnoreCase(primaryModel.trim());
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
