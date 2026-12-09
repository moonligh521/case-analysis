package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalCheckpointEnum;
import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationRun;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationStageCodes;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 将案情旁路评测双写到平台 EvaluationPort。失败只告警，保留旧 legal_eval_* 写入与查询。
 */
@Log4j2
public class CaseAnalysisEvaluationPlatformAdapter {

    private final EvaluationPort port;
    private final boolean writeEnabled;

    public CaseAnalysisEvaluationPlatformAdapter(EvaluationPort port, boolean writeEnabled) {
        this.port = port;
        this.writeEnabled = writeEnabled && port != null;
    }

    public void record(String sessionId, String stageCode, String runId, String scorecardCode, String status) {
        if (!writeEnabled || !StringUtils.hasText(sessionId) || !StringUtils.hasText(stageCode)) {
            return;
        }
        try {
            port.record(new EvaluationRun(
                    null,
                    runId,
                    new AggregateRef(AggregateTypes.CASE_ANALYSIS, sessionId, "demo-tenant", null),
                    "CASE_ANALYSIS",
                    stageCode,
                    null,
                    null,
                    "case-analysis-live",
                    sessionId,
                    scorecardCode,
                    null,
                    status == null ? "PENDING" : status));
        } catch (RuntimeException observationFailure) {
            log.warn("platform evaluation dual-write failed sessionId={}: {}", sessionId, observationFailure.getMessage());
        }
    }

    public void record(String sessionId, int checkpoint, String runId, String scorecardCode, String status) {
        record(sessionId, stageCode(checkpoint), runId, scorecardCode, status);
    }

    static String stageCode(int checkpoint) {
        CaseAnalysisEvalCheckpointEnum known = CaseAnalysisEvalCheckpointEnum.getByCode(checkpoint);
        if (known == null) {
            return "ANALYSIS_CHECKPOINT_" + checkpoint;
        }
        return switch (known) {
            case SYNC -> EvaluationStageCodes.ANALYSIS_SYNC;
            case ORGANIZE -> EvaluationStageCodes.ANALYSIS_ORGANIZE;
            case DISPUTE -> EvaluationStageCodes.ANALYSIS_DISPUTE;
            case RESULTS -> EvaluationStageCodes.ANALYSIS_RESULT_PACKAGE;
            case MATERIAL_CONFIRM -> EvaluationStageCodes.ANALYSIS_MATERIAL_CONFIRM;
            case RESULT_JUDGMENT -> EvaluationStageCodes.ANALYSIS_RESULT_JUDGMENT;
            case RESULT_LAW -> EvaluationStageCodes.ANALYSIS_RESULT_LAW;
            case RESULT_OPINION -> EvaluationStageCodes.ANALYSIS_RESULT_OPINION;
            case RESULT_EVIDENCE -> EvaluationStageCodes.ANALYSIS_RESULT_EVIDENCE;
            case RESULT_EXTEND -> EvaluationStageCodes.ANALYSIS_RESULT_EXTEND;
        };
    }
}
