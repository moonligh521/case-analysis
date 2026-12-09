package com.moonligh.caseanalysis.service.caseanalysis.slo;

/**
 * 共享阶段墙钟：排队 / 首 token / 生成共用同一 totalMs，禁止子调用各自另开 180s。
 */
public final class StageDeadline {

    private final String stageRunId;
    private final long startedAtMs;
    private final long totalMs;
    private final long queueDeadlineMs;
    private final long firstTokenDeadlineMs;
    private final long generationDeadlineMs;

    private StageDeadline(
            String stageRunId,
            long startedAtMs,
            long totalMs,
            long queueDeadlineMs,
            long firstTokenDeadlineMs,
            long generationDeadlineMs) {
        this.stageRunId = stageRunId;
        this.startedAtMs = startedAtMs;
        this.totalMs = totalMs;
        this.queueDeadlineMs = queueDeadlineMs;
        this.firstTokenDeadlineMs = firstTokenDeadlineMs;
        this.generationDeadlineMs = generationDeadlineMs;
    }

    public static StageDeadline start(
            String stageRunId,
            long totalMs,
            long queueDeadlineMs,
            long firstTokenDeadlineMs,
            long generationDeadlineMs) {
        return new StageDeadline(
                stageRunId == null ? "" : stageRunId,
                System.currentTimeMillis(),
                Math.max(1L, totalMs),
                Math.max(1L, queueDeadlineMs),
                Math.max(1L, firstTokenDeadlineMs),
                Math.max(1L, generationDeadlineMs));
    }

    public String stageRunId() {
        return stageRunId;
    }

    public long totalBudgetMs() {
        return totalMs;
    }

    public long queueBudgetMs() {
        return queueDeadlineMs;
    }

    public long elapsedMs() {
        return System.currentTimeMillis() - startedAtMs;
    }

    public long remainingTotalMs() {
        return Math.max(0L, totalMs - elapsedMs());
    }

    public long remainingGenerationMs() {
        return Math.min(remainingTotalMs(), Math.max(0L, generationDeadlineMs - elapsedMs()));
    }

    public void assertQueueOk() {
        if (elapsedMs() > queueDeadlineMs || remainingTotalMs() <= 0L) {
            throw new DeadlineExceededException("QUEUE", stageRunId);
        }
    }

    public void assertFirstTokenOk() {
        if (elapsedMs() > firstTokenDeadlineMs || remainingTotalMs() <= 0L) {
            throw new DeadlineExceededException("FIRST_TOKEN", stageRunId);
        }
    }

    public void assertGenerationOk() {
        if (elapsedMs() > generationDeadlineMs || remainingTotalMs() <= 0L) {
            throw new DeadlineExceededException("GENERATION", stageRunId);
        }
    }
}
