package com.moonligh.caseanalysis.infra.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import java.util.List;
import java.util.Optional;

/** 节点质量报告持久化。 */
public interface CaseAnalysisQualityReportRepository {

    void insert(NodeQualityReport report, String runId, String stepRunId);

    Optional<NodeQualityReport> findByStepRunId(String stepRunId);

    List<NodeQualityReport> findByRunId(String runId);
}
