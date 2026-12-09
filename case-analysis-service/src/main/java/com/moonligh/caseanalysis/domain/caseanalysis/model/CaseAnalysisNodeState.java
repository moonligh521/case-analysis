package com.moonligh.caseanalysis.domain.caseanalysis.model;

/**
 * 节点四层状态分离：技术执行 ≠ 业务降级 ≠ 局部/终检质量 ≠ 发布。
 * <p>Batch A 最小落地：先支撑 publish / degraded 判定；后续批次再全量接线。
 */
@lombok.Data
public class CaseAnalysisNodeState {

    /** RUNNING | SUCCEEDED | FAILED | TIMEOUT */
    private String technicalStatus = "SUCCEEDED";

    /** NORMAL | NO_DATA | DEGRADED | BLOCKED_EVIDENCE_GAP */
    private String businessStatus = "NORMAL";

    /** PENDING | PASSED | FAILED */
    private String localQuality = "PENDING";

    /** PENDING | PASSED | FAILED */
    private String finalQuality = "PENDING";

    /** DRAFT | BLOCKED | PUBLISHED */
    private String publishStatus = "DRAFT";

    public boolean isDegradedOrBlocked() {
        return "DEGRADED".equalsIgnoreCase(businessStatus)
                || "BLOCKED_EVIDENCE_GAP".equalsIgnoreCase(businessStatus);
    }

    public static CaseAnalysisNodeState normalSucceeded() {
        CaseAnalysisNodeState s = new CaseAnalysisNodeState();
        s.setTechnicalStatus("SUCCEEDED");
        s.setBusinessStatus("NORMAL");
        return s;
    }

    public static CaseAnalysisNodeState degraded(String reason) {
        CaseAnalysisNodeState s = new CaseAnalysisNodeState();
        s.setTechnicalStatus("SUCCEEDED");
        s.setBusinessStatus("DEGRADED");
        s.setLocalQuality("FAILED");
        s.setFinalQuality("FAILED");
        s.setPublishStatus("BLOCKED");
        return s;
    }
}
