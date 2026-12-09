package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import org.springframework.stereotype.Service;

/** 评估 → 写入 NodeRun → 持久化；BLOCK 模式下未通过则阻断。 */
@Service
public class NodeQualityEvaluationService {

    private final NodeQualityEvaluatorRegistry registry;
    private final CaseAnalysisQualityReportRepository qualityReportRepository;
    private final QualityEnforcementProperties properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.infra.caseanalysis.execution.NodeObservationPublisher observationPublisher;

    public NodeQualityEvaluationService(
            NodeQualityEvaluatorRegistry registry,
            CaseAnalysisQualityReportRepository qualityReportRepository,
            QualityEnforcementProperties properties) {
        this.registry = registry;
        this.qualityReportRepository = qualityReportRepository;
        this.properties = properties == null ? new QualityEnforcementProperties() : properties;
    }

    public NodeQualityReport evaluateAndPersist(NodeQualityContext ctx) {
        if (ctx == null || ctx.getNodeCode() == null || ctx.getNodeCode().isBlank()) {
            throw new IllegalArgumentException("NodeQualityContext.nodeCode required");
        }
        NodeQualityReport report = registry.require(ctx.getNodeCode()).evaluate(ctx);
        if (ctx.getDoc() != null && ctx.getStepRunId() != null) {
            CaseAnalysisNodeRunSupport.recordQuality(ctx.getDoc(), ctx.getStepRunId(), report);
        }
        qualityReportRepository.insert(report, ctx.getRunId(), ctx.getStepRunId());
        if (observationPublisher != null) {
            observationPublisher.publishQuality(report);
        }
        if (properties.mode() == QualityEnforcementMode.BLOCK && !report.passed()) {
            if (ctx.getDoc() != null && ctx.getStepRunId() != null) {
                CaseAnalysisNodeRunSupport.block(
                        ctx.getDoc(),
                        ctx.getStepRunId(),
                        "BLOCKED_QUALITY",
                        "node quality failed: " + ctx.getNodeCode());
            }
        }
        return report;
    }
}
