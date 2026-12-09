package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import java.util.concurrent.Callable;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 成果阶段预算：并发上限 + 阶段墙钟。
 * <p>获取许可与开工前均检查 {@link #expired()}，避免五 tab 无限拖长。
 * <p>P08/P09 分片并行时复用同一 permit 池，不得另开无上限线程。
 */
public final class ResultsStageBudget {

    private final Semaphore permits;
    private final int maxConcurrent;
    private final long acquireTimeoutMs;
    private final long stageDeadlineAtMs;

    public ResultsStageBudget(int maxConcurrent, long acquireTimeoutMs) {
        this(maxConcurrent, acquireTimeoutMs, Long.MAX_VALUE / 4);
    }

    public ResultsStageBudget(int maxConcurrent, long acquireTimeoutMs, long totalMs) {
        this.maxConcurrent = Math.max(1, maxConcurrent);
        this.permits = new Semaphore(this.maxConcurrent, true);
        this.acquireTimeoutMs = Math.max(1L, acquireTimeoutMs);
        long budget = Math.max(1L, totalMs);
        long now = System.currentTimeMillis();
        // 防止 now+budget 溢出
        this.stageDeadlineAtMs = budget >= Long.MAX_VALUE - now ? Long.MAX_VALUE : now + budget;
    }

    /**
     * 分片扇出专用 permit 池（墙钟继承调用方剩余时间）。
     * <p>获取许可可等到本阶段墙钟结束：LLM 持有 permit 常达数十秒，硬编码 5s
     * 会导致第 N 片在前几片仍在跑时必败 {@code RESULTS_STAGE_BUDGET_EXHAUSTED}。
     */
    public static ResultsStageBudget forShardFanOut(int maxConcurrent, long remainingMs) {
        long rem = Math.max(1L, remainingMs);
        return new ResultsStageBudget(maxConcurrent, rem, rem);
    }

    public boolean expired() {
        return System.currentTimeMillis() >= stageDeadlineAtMs;
    }

    public long remainingMs() {
        return Math.max(0L, stageDeadlineAtMs - System.currentTimeMillis());
    }

    /** 测试可见：分片扇出应将 acquire 设为完整阶段墙钟。 */
    long acquireTimeoutMs() {
        return acquireTimeoutMs;
    }

    public int maxConcurrent() {
        return maxConcurrent;
    }

    public boolean tryAcquire() throws InterruptedException {
        if (expired()) {
            return false;
        }
        long wait = Math.min(acquireTimeoutMs, remainingMs());
        if (wait <= 0L) {
            return false;
        }
        return permits.tryAcquire(wait, TimeUnit.MILLISECONDS);
    }

    public void release() {
        permits.release();
    }

    public int availablePermits() {
        return permits.availablePermits();
    }

    /** 在 permit 保护下执行分片任务；获取失败则抛出。 */
    public <T> T withPermit(Callable<T> task) throws Exception {
        if (!tryAcquire()) {
            throw new IllegalStateException("RESULTS_STAGE_BUDGET_EXHAUSTED");
        }
        try {
            return task.call();
        } finally {
            release();
        }
    }
}
