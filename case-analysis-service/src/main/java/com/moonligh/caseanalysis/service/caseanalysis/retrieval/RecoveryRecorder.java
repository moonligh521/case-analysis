package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.TabExecutionResult;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P03–P11 统一恢复记录；FALLBACK_OK 只做对外兼容映射。 */
@Component
public class RecoveryRecorder {

    public static final String MODEL_OK = "MODEL_OK";
    public static final String MODEL_RETRY_OK = "MODEL_RETRY_OK";
    public static final String RULE_BASED_OK = "RULE_BASED_OK";
    public static final String MCP_RETRY_OK = "MCP_RETRY_OK";
    public static final String BUSINESS_NOT_APPLICABLE = "BUSINESS_NOT_APPLICABLE";
    public static final String TECHNICAL_FAILED = "TECHNICAL_FAILED";

    public RecoveryRecord record(
            CaseAnalysisSessionDocument doc,
            String node,
            String retrievalRunId,
            String failureLayer,
            String originalStatus,
            List<RecoveryRecord.RecoveryAttempt> attempts,
            String finalStatus,
            String impact) {
        RecoveryRecord record = new RecoveryRecord();
        record.setRecordId("recover-" + UUID.randomUUID().toString().replace("-", ""));
        record.setNode(node);
        record.setRetrievalRunId(retrievalRunId);
        record.setFailureLayer(failureLayer);
        record.setOriginalStatus(originalStatus);
        record.setAttemptDetails(attempts == null ? new ArrayList<>() : new ArrayList<>(attempts));
        record.setAttempts(record.getAttemptDetails().size());
        record.setFinalStatus(normalize(finalStatus));
        record.setImpact(impact);
        record.setCreatedAt(LocalDateTime.now());
        if (doc != null) {
            synchronized (doc) {
                if (doc.getRecoveryRecords() == null) {
                    doc.setRecoveryRecords(new ArrayList<>());
                }
                doc.getRecoveryRecords().add(record);
            }
        }
        return record;
    }

    public static String normalize(String status) {
        if (!StringUtils.hasText(status) || TabExecutionResult.FALLBACK_OK.equals(status)) {
            return TECHNICAL_FAILED;
        }
        if (MODEL_OK.equals(status)
                || MODEL_RETRY_OK.equals(status)
                || RULE_BASED_OK.equals(status)
                || MCP_RETRY_OK.equals(status)
                || BUSINESS_NOT_APPLICABLE.equals(status)
                || TECHNICAL_FAILED.equals(status)
                || TabExecutionResult.DEGRADED.equals(status)) {
            return status;
        }
        if (TabExecutionResult.MODEL_RETRY_OK.equals(status) || TabExecutionResult.RULE_BASED_OK.equals(status)) {
            return status;
        }
        if (TabExecutionResult.TECHNICAL_FAILURE.equals(status)) {
            return TECHNICAL_FAILED;
        }
        return status;
    }

    public static String mapFromFallback(String outcome, String failurePhase) {
        if (!TabExecutionResult.FALLBACK_OK.equals(outcome)) {
            return normalize(outcome);
        }
        if ("MODEL_OUTPUT".equals(failurePhase) || "HANDLER".equals(failurePhase)) {
            return RULE_BASED_OK;
        }
        return TECHNICAL_FAILED;
    }

    public static String latestFinalStatus(CaseAnalysisSessionDocument doc, String node) {
        if (doc == null || doc.getRecoveryRecords() == null || !StringUtils.hasText(node)) {
            return null;
        }
        for (int i = doc.getRecoveryRecords().size() - 1; i >= 0; i--) {
            RecoveryRecord record = doc.getRecoveryRecords().get(i);
            if (record != null && node.equals(record.getNode()) && StringUtils.hasText(record.getFinalStatus())) {
                return record.getFinalStatus();
            }
        }
        return null;
    }
}
