package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P03 单一就绪决策：质量、主体、关键事实必须同口输出，禁止 84 + READY。
 */
@Component
public class P03ReadinessGate {

    public static final String READY_FOR_EVIDENCE_COMPLETION = "READY_FOR_EVIDENCE_COMPLETION";

    public record QualitySignals(
            Boolean qualityPassed,
            Integer qualityScore,
            int partyDefectCount,
            List<String> missingFactKeys,
            String factCompleteness) {

        public static QualitySignals fromMeta(Map<String, Object> meta) {
            if (meta == null || meta.isEmpty()) {
                return new QualitySignals(null, null, 0, List.of(), null);
            }
            Boolean passed = meta.get("qualityPassed") instanceof Boolean b ? b : null;
            Integer score = meta.get("qualityScore") instanceof Number n ? n.intValue() : null;
            int party = meta.get("partyDefectCount") instanceof Number n ? n.intValue() : 0;
            List<String> missing = meta.get("missingFactKeys") instanceof List<?> list
                    ? list.stream().filter(x -> x != null).map(String::valueOf).toList()
                    : List.of();
            String completeness = meta.get("factCompleteness") == null
                    ? null
                    : String.valueOf(meta.get("factCompleteness"));
            return new QualitySignals(passed, score, party, missing, completeness);
        }
    }

    public record Readiness(
            boolean canRunDownstream,
            boolean allowDisputeAndRetrievalOnly,
            String reasonCode,
            String message) {}

    public Readiness evaluate(CaseOrganizeSnapshot snap, CaseAnalysisSessionDocument doc) {
        return evaluate(snap, doc, null);
    }

    public Readiness evaluate(
            CaseOrganizeSnapshot snap, CaseAnalysisSessionDocument doc, QualitySignals quality) {
        if (snap == null) {
            return new Readiness(false, false, "NO_ORGANIZE", "缺少案情梳理快照");
        }
        QualitySignals q = quality == null ? QualitySignals.fromMeta(Map.of()) : quality;

        if (hasPendingPartyIdentity(snap, doc) || q.partyDefectCount() > 0
                || missingCriticalFacts(snap, q)
                || paymentPlanIncomplete(snap)
                || Boolean.FALSE.equals(q.qualityPassed())
                || (q.qualityScore() != null && q.qualityScore() < 85)) {
            return new Readiness(
                    true,
                    true,
                    "READY_WITH_RISK",
                    "存在待核主体、缺材或质量风险，可继续分析，相关结论将降置信度");
        }
        return new Readiness(true, false, "READY", "案情就绪");
    }

    public void apply(CaseOrganizeSnapshot snap, CaseAnalysisSessionDocument doc, Readiness readiness) {
        if (snap == null || readiness == null) {
            return;
        }
        snap.setReadinessCode(readiness.reasonCode());
        snap.setReadinessMessage(readiness.message());
        snap.setCanRunDownstream(readiness.canRunDownstream());
        if (readiness.canRunDownstream()) {
            return;
        }
        if (snap.getPendingCheckItems() == null) {
            snap.setPendingCheckItems(new ArrayList<>());
        }
        String msg = "[系统][READINESS] " + readiness.message();
        boolean exists = snap.getPendingCheckItems().stream()
                .anyMatch(p -> p != null && msg.equals(p.getMessage()));
        if (!exists) {
            PendingCheck check = new PendingCheck();
            check.setCheckId("P03_READINESS:" + readiness.reasonCode());
            check.setMessage(msg);
            check.setCategory("EVIDENCE");
            check.setSemanticTopic(readiness.reasonCode());
            check.setKind("USER_INPUT_REQUIRED");
            check.setPriority("P0");
            check.setStatus("PENDING");
            check.setProducer("P03ReadinessGate");
            check.setUserActionRequired(true);
            snap.getPendingCheckItems().add(check);
            PendingCheckMerger.normalizeSnapshot(snap);
        }
    }

    private static boolean hasPendingPartyIdentity(CaseOrganizeSnapshot snap, CaseAnalysisSessionDocument doc) {
        if (doc != null && doc.getPartyIdentityTasks() != null) {
            boolean pending = doc.getPartyIdentityTasks().stream()
                    .anyMatch(t -> t != null
                            && t.getStatus() != null
                            && "PENDING_MANUAL".equalsIgnoreCase(t.getStatus().name()));
            if (pending) {
                return true;
            }
        }
        if (doc != null && doc.getPartyResolutions() != null) {
            boolean pending = doc.getPartyResolutions().stream()
                    .anyMatch(p -> p != null && "PENDING_VERIFY".equalsIgnoreCase(p.getStatus()));
            if (pending) {
                return true;
            }
        }
        if (snap.getPendingCheckItems() == null) {
            return false;
        }
        return snap.getPendingCheckItems().stream()
                .anyMatch(p -> p != null
                        && ("PARTY_IDENTITY".equalsIgnoreCase(p.getSemanticTopic())
                                || (p.getMessage() != null && p.getMessage().contains("主体同一性"))));
    }

    private static boolean missingCriticalFacts(CaseOrganizeSnapshot snap, QualitySignals q) {
        if (q.missingFactKeys() != null) {
            for (String key : q.missingFactKeys()) {
                if (!StringUtils.hasText(key)) {
                    continue;
                }
                String k = key.trim().toUpperCase(Locale.ROOT);
                if (k.equals("BREACH")
                        || k.equals("PARTY")
                        || k.equals("PAYMENT")
                        || k.contains("BREACH")
                        || k.contains("PARTY")
                        || k.contains("PAYMENT")) {
                    return true;
                }
            }
        }
        if (snap.getPendingCheckItems() == null) {
            return false;
        }
        return snap.getPendingCheckItems().stream().anyMatch(p -> {
            if (p == null) {
                return false;
            }
            String topic = p.getSemanticTopic() == null ? "" : p.getSemanticTopic().trim();
            return "BREACH".equalsIgnoreCase(topic)
                    || "PARTY".equalsIgnoreCase(topic)
                    || "PAYMENT".equalsIgnoreCase(topic)
                    || "CRITICAL_FACT".equalsIgnoreCase(topic);
        });
    }

    private static boolean paymentPlanIncomplete(CaseOrganizeSnapshot snap) {
        List<ContractPaymentPhase> phases = snap.getPaymentPhases();
        if (phases == null || phases.isEmpty()) {
            return false;
        }
        for (ContractPaymentPhase p : phases) {
            if (p == null) {
                return true;
            }
            boolean hasAmount = StringUtils.hasText(p.getAmount()) || StringUtils.hasText(p.getRatio());
            boolean hasTrigger = StringUtils.hasText(p.getConditions()) || StringUtils.hasText(p.getDueRule());
            if (!hasAmount || !hasTrigger) {
                return true;
            }
        }
        return false;
    }
}
