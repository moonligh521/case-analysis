package com.moonligh.caseanalysis.service.caseanalysis.slo;

/** 阶段预算超限。 */
public final class DeadlineExceededException extends IllegalStateException {

    private final String phase;

    public DeadlineExceededException(String phase, String stageRunId) {
        super("StageDeadline exceeded phase=" + phase + " stageRunId=" + stageRunId);
        this.phase = phase == null ? "UNKNOWN" : phase;
    }

    public String phase() {
        return phase;
    }
}
