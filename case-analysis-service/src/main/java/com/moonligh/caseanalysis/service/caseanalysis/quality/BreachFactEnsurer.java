package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.util.StringUtils;

/**
 * 主张违约但证据未证实时，确保存在待核 BREACH 事实/缺口，避免下游空窗。
 */
public final class BreachFactEnsurer {

    public static final String BREACH_PENDING_PREFIX = "[待核][BREACH] ";
    public static final String BREACH_CHECK_ID = "CONTRACT:BREACH_PENDING_VERIFY";

    private BreachFactEnsurer() {}

    public static void ensure(CaseOrganizeSnapshot snap, P03EvidenceLedger ledger) {
        if (snap == null) {
            return;
        }
        if (!claimAssertsBreach(snap) && !hasPaymentPhases(snap, ledger)) {
            return;
        }
        if (hasBreachSignal(snap)) {
            return;
        }
        // 主张违约但未证实：写入待核事实 + pending check。
        List<String> facts = snap.getFacts() == null ? new ArrayList<>() : new ArrayList<>(snap.getFacts());
        facts.add(BREACH_PENDING_PREFIX + "主张违约/欠付，条件成就与违约事实待核");
        snap.setFacts(facts);

        List<PendingCheck> checks = snap.getPendingCheckItems() == null
                ? new ArrayList<>()
                : new ArrayList<>(snap.getPendingCheckItems());
        boolean exists = checks.stream()
                .anyMatch(c -> c != null && BREACH_CHECK_ID.equals(c.getCheckId()));
        if (!exists) {
            PendingCheck check = new PendingCheck();
            check.setCheckId(BREACH_CHECK_ID);
            check.setKind("DETERMINISTIC_GAP");
            check.setPriority("P0");
            check.setStatus("PENDING");
            check.setCategory("BREACH");
            check.setSemanticTopic("BREACH");
            check.setEvidenceTopic("BREACH");
            check.setMessage("主张违约/欠付，请补齐条件成就与违约证明材料");
            check.setImpact("影响违约责任与应付期款认定");
            check.setProducer("BreachFactEnsurer");
            check.setGenerationSource("LEDGER");
            check.setUserActionRequired(true);
            checks.add(check);
            snap.setPendingCheckItems(checks);
            PendingCheckMerger.normalizeSnapshot(snap);
        }
    }

    private static boolean hasPaymentPhases(CaseOrganizeSnapshot snap, P03EvidenceLedger ledger) {
        if (snap.getPaymentPhases() != null && !snap.getPaymentPhases().isEmpty()) {
            return true;
        }
        return ledger != null && ledger.hasPaymentPlan();
    }

    private static boolean claimAssertsBreach(CaseOrganizeSnapshot snap) {
        if (containsBreachToken(join(snap.getClaims()))) {
            return true;
        }
        if (containsBreachToken(join(snap.getFacts()))) {
            return true;
        }
        return false;
    }

    private static boolean hasBreachSignal(CaseOrganizeSnapshot snap) {
        if (snap.getFacts() != null) {
            for (String f : snap.getFacts()) {
                if (containsBreachToken(f) || (f != null && f.contains(BREACH_PENDING_PREFIX))) {
                    return true;
                }
            }
        }
        if (snap.getPendingCheckItems() != null) {
            for (PendingCheck c : snap.getPendingCheckItems()) {
                if (c == null) {
                    continue;
                }
                if (BREACH_CHECK_ID.equals(c.getCheckId())
                        || containsBreachToken(c.getCategory())
                        || containsBreachToken(c.getSemanticTopic())
                        || containsBreachToken(c.getEvidenceTopic())
                        || containsBreachToken(c.getMessage())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsBreachToken(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String s = raw.toUpperCase(Locale.ROOT);
        return s.contains("BREACH")
                || raw.contains("违约")
                || raw.contains("欠付")
                || raw.contains("尚欠")
                || raw.contains("拒付");
    }

    private static String join(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }
        return String.join(" ", lines);
    }
}
