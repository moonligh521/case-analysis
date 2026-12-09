package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;

/** BLOCK 模式下节点质量未通过时抛出；调用方须已对 NodeRun 执行 block。 */
public class QualityBlockedException extends IllegalStateException {

    private final String nodeCode;
    private final NodeQualityReport report;

    public QualityBlockedException(String nodeCode, NodeQualityReport report) {
        super(QualitySloBridge.BLOCKED_QUALITY + ": node=" + nodeCode + " quality gate failed"
                + (report == null ? "" : " score=" + report.getScore()));
        this.nodeCode = nodeCode;
        this.report = report;
    }

    public String nodeCode() {
        return nodeCode;
    }

    public NodeQualityReport report() {
        return report;
    }
}
