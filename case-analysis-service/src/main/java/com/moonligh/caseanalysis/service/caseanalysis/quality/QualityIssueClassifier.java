package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import org.springframework.stereotype.Component;

/** 将 P11 issue code 映射为 {@link QualityIssueDisposition}。 */
@Component
public class QualityIssueClassifier {

    public QualityIssueDisposition classify(CaseGuardIssue issue) {
        if (issue == null || issue.getCode() == null || issue.getCode().isBlank()) {
            return QualityIssueDisposition.HUMAN_VERIFY;
        }
        String code = issue.getCode();
        return switch (code) {
            case "PAYMENT_CONDITION_UNPROVEN",
                    "PAYMENT_EVIDENCE_GAP",
                    "BREACH_FACT_INCOMPLETE",
                    "FACT_COMPLETENESS_MISSING",
                    "ATTACHMENT_FACT_LOST",
                    "EVIDENCE_UPLOADED_AS_TO_COLLECT",
                    "EVIDENCE_NOT_IN_UPLOADS" -> QualityIssueDisposition.EXTERNAL_EVIDENCE;
            case "ARTICLE_UNRESOLVED",
                    "CITATION_UNRESOLVED",
                    "CITATION_INSUFFICIENT",
                    "UNSTRUCTURED_CITATION",
                    "CASE_UNRESOLVED" -> QualityIssueDisposition.RETRIEVAL_GAP;
            case "PARTY_NAME_PENDING_VERIFY" -> QualityIssueDisposition.IDENTITY_PENDING_VERIFY;
            case "BLOCKED_QUALITY",
                    "BLOCKED_GUARD",
                    "BLOCKED_TIMEOUT" -> QualityIssueDisposition.HUMAN_VERIFY;
            case "BLOCKED_DEGRADED",
                    "MODEL_EMPTY_RESPONSE",
                    "MODEL_TIMEOUT" -> QualityIssueDisposition.REGENERATE_ONCE;
            case "CITATION_SCRUBBED",
                    "CITATION_SOURCE_NOT_IN_SNAPSHOT",
                    "DUPLICATE_CASE_CITATION",
                    "EMPTY_TO_COLLECT",
                    "TO_COLLECT_MISSING",
                    "PAYMENT_CONCLUSION_REPAIRED",
                    "EMPTY_PURIFY_REJECTED",
                    "TOOL_TRACE_MISMATCH",
                    "TOOL_EVIDENCE_UNREFERENCED" -> QualityIssueDisposition.PATCH;
            case "EMPTY_SHELL",
                    "EVIDENCE_CLASSIFICATION_ONLY",
                    "SOURCE_TRACE_MISSING",
                    "FACT_PROJECTION_STALE",
                    "CLAIM_AS_FACT",
                    "SNAPSHOT_REFERENCE_UNRESOLVED",
                    "CASE_SOURCE_INCONSISTENT",
                    "CASE_SOURCE_MISMATCH" -> QualityIssueDisposition.REGENERATE_ONCE;
            default -> {
                if (code.startsWith("P03_PAYMENT_PHASE")) {
                    yield QualityIssueDisposition.REGENERATE_ONCE;
                }
                if (code.startsWith("LOCKED_FACTS_") || "ABSOLUTE_WORDING".equals(code)) {
                    yield QualityIssueDisposition.HUMAN_VERIFY;
                }
                yield QualityIssueDisposition.HUMAN_VERIFY;
            }
        };
    }

    public boolean allowsAutoRepair(QualityIssueDisposition disposition) {
        return disposition == QualityIssueDisposition.REGENERATE_ONCE;
    }

    public boolean allowsInMemoryPatch(QualityIssueDisposition disposition) {
        return disposition == QualityIssueDisposition.PATCH;
    }
}
