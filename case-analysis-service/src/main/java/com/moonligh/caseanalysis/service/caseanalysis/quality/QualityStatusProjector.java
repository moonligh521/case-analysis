package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 将 guard / nodeRuns 投影为页面 qualityStatus、timing 与 §10 节点详情。 */
public final class QualityStatusProjector {

    private QualityStatusProjector() {}

    public static String fromGuard(CaseGuardResult guard) {
        if (guard == null || Boolean.TRUE.equals(guard.getPassed())) {
            return "OK";
        }
        QualityIssueClassifier classifier = new QualityIssueClassifier();
        boolean needEvidence = false;
        boolean needStatute = false;
        boolean needIdentity = false;
        boolean needHuman = false;
        if (guard.getIssueItems() != null) {
            for (CaseGuardIssue issue : guard.getIssueItems()) {
                QualityIssueDisposition d = classifier.classify(issue);
                switch (d) {
                    case EXTERNAL_EVIDENCE -> needEvidence = true;
                    case RETRIEVAL_GAP -> needStatute = true;
                    case IDENTITY_PENDING_VERIFY -> needIdentity = true;
                    case HUMAN_VERIFY -> needHuman = true;
                    default -> {
                    }
                }
            }
        }
        if (needEvidence) {
            return "NEED_EVIDENCE";
        }
        if (needStatute) {
            return "NEED_EXACT_STATUTE";
        }
        if (needIdentity) {
            return "NEED_IDENTITY_VERIFY";
        }
        if (needHuman) {
            return "NEED_HUMAN_REVIEW";
        }
        return Boolean.FALSE.equals(guard.getPassed()) ? "NEED_HUMAN_REVIEW" : "OK";
    }

    public static Map<String, Object> timingFromNodeRuns(List<NodeRunRecord> runs) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (runs == null || runs.isEmpty()) {
            return out;
        }
        for (NodeRunRecord r : runs) {
            if (r == null || r.getPromptNode() == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("queuedAt", r.getQueuedAt());
            row.put("requestSentAt", r.getRequestSentAt());
            row.put("firstTokenAt", r.getFirstTokenAt());
            row.put("finishedAt", r.getFinishedAt());
            row.put("elapsedMs", r.getElapsedMs());
            row.put("deadlineExceededPhase", r.getDeadlineExceededPhase());
            row.put("modelName", r.getModelName());
            row.put("budgetMs", r.getBudgetMs());
            row.put("deadlineStatus", r.getDeadlineStatus());
            out.put(r.getPromptNode() + (r.getTargetRef() == null ? "" : "@" + r.getTargetRef()), row);
        }
        return out;
    }

    /** 设计 §10：节点 API 形状（status 与 quality.status 分离）。 */
    public static Map<String, Object> nodeApiShape(NodeRunRecord r) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (r == null) {
            return out;
        }
        out.put("nodeCode", r.getPromptNode());
        out.put("status", r.getStatus());
        out.put("runId", r.getRunId());
        out.put("targetRef", r.getTargetRef());

        Map<String, Object> quality = new LinkedHashMap<>();
        quality.put("score", r.getQualityScore());
        quality.put("status", r.getQualityStatus());
        quality.put("criticalDefects", criticalDefectSummaries(r));
        out.put("quality", quality);

        Map<String, Object> timing = new LinkedHashMap<>();
        timing.put("elapsedMs", r.getElapsedMs());
        timing.put("budgetMs", r.getBudgetMs());
        Object remaining = r.getMeta() == null ? null : r.getMeta().get("analysisRemainingMs");
        if (remaining == null && r.getMeta() != null) {
            remaining = r.getMeta().get("budgetMs");
        }
        timing.put("analysisRemainingMs", remaining);
        timing.put("deadlineStatus", r.getDeadlineStatus());
        out.put("timing", timing);

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("inputChars", r.getInputChars());
        context.put("candidateFacts", r.getCandidateFacts());
        context.put("includedFacts", r.getIncludedFacts());
        if (r.getMeta() != null && r.getMeta().get("trimmed") != null) {
            context.put("trimmed", r.getMeta().get("trimmed"));
        }
        out.put("context", context);
        return out;
    }

    public static List<Map<String, Object>> projectNodeDetails(List<NodeRunRecord> runs) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (runs == null) {
            return out;
        }
        for (NodeRunRecord r : runs) {
            if (r == null || r.getPromptNode() == null) {
                continue;
            }
            out.add(nodeApiShape(r));
        }
        return out;
    }

    private static List<Map<String, Object>> criticalDefectSummaries(NodeRunRecord r) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (r.getMeta() != null && r.getMeta().get("quality") instanceof NodeQualityReport report
                && report.getCriticalDefects() != null) {
            for (CriticalDefect d : report.getCriticalDefects()) {
                if (d == null) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("code", d.getCode() == null ? null : d.getCode().name());
                row.put("severity", d.getSeverity());
                row.put("fieldPath", d.getFieldPath());
                row.put("message", d.getMessage());
                out.add(row);
            }
        }
        return out;
    }
}
