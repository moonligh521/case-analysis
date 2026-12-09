package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 仅对白名单字段做相斥判定；不同验收层级等不得判冲突。 */
@Component
public class ConflictComparator {

    public record ConflictDecision(
            String conflictField, String leftValue, String rightValue, String reason) {}

    private static final Set<String> CONFLICT_FIELDS = Set.of(
            "CONTRACT_PARTY",
            "CONTRACT_AMOUNT",
            "PAYMENT_AMOUNT",
            "PAYMENT_STATUS",
            "ACCEPTANCE_STATUS",
            "CONTRACT_DATE");

    public Optional<ConflictDecision> compare(ConflictComparableFact left, ConflictComparableFact right) {
        if (left == null || right == null) {
            return Optional.empty();
        }
        if (!StringUtils.hasText(left.factField()) || !left.factField().equals(right.factField())) {
            return Optional.empty();
        }
        if (!CONFLICT_FIELDS.contains(left.factField())) {
            return Optional.empty();
        }
        if (!sameScope(left, right)) {
            return Optional.empty();
        }
        if (isNonConflictAcceptancePair(left, right)) {
            return Optional.empty();
        }
        String lv = normalizeValue(left.normalizedValue());
        String rv = normalizeValue(right.normalizedValue());
        if (!StringUtils.hasText(lv) || !StringUtils.hasText(rv) || lv.equals(rv)) {
            return Optional.empty();
        }
        if (isOcrVariant(lv, rv)) {
            return Optional.empty();
        }
        if ("PAYMENT_STATUS".equals(left.factField()) && !isExclusivePaymentStatus(lv, rv)) {
            return Optional.empty();
        }
        if ("ACCEPTANCE_STATUS".equals(left.factField()) && !isExclusiveAcceptanceStatus(lv, rv)) {
            return Optional.empty();
        }
        return Optional.of(new ConflictDecision(left.factField(), lv, rv, "MUTUALLY_EXCLUSIVE"));
    }

    private static boolean sameScope(ConflictComparableFact left, ConflictComparableFact right) {
        return eqOrBlank(left.contractKey(), right.contractKey())
                && eqOrBlank(left.partyKey(), right.partyKey())
                && eqOrBlank(left.subjectKey(), right.subjectKey())
                && eqOrBlank(left.temporalScope(), right.temporalScope());
    }

    private static boolean eqOrBlank(String a, String b) {
        if (!StringUtils.hasText(a) || !StringUtils.hasText(b)) {
            return true;
        }
        return a.equals(b);
    }

    private static boolean isNonConflictAcceptancePair(ConflictComparableFact left, ConflictComparableFact right) {
        String lv = safe(left.normalizedValue());
        String rv = safe(right.normalizedValue());
        // 到货/初验/总包/项目验收与终验/整改属于不同层级
        boolean leftArrival = containsAny(lv, "到货验收", "初验", "总包验收", "项目验收", "到货");
        boolean rightArrival = containsAny(rv, "到货验收", "初验", "总包验收", "项目验收", "到货");
        boolean leftFinal = containsAny(lv, "终验", "竣工验收", "整改");
        boolean rightFinal = containsAny(rv, "终验", "竣工验收", "整改");
        if ((leftArrival && rightFinal) || (rightArrival && leftFinal)) {
            return true;
        }
        if ((containsAny(lv, "初验") && containsAny(rv, "终验"))
                || (containsAny(rv, "初验") && containsAny(lv, "终验"))) {
            return true;
        }
        if ((containsAny(lv, "整改") && containsAny(rv, "到货"))
                || (containsAny(rv, "整改") && containsAny(lv, "到货"))) {
            return true;
        }
        return false;
    }

    private static boolean isExclusivePaymentStatus(String left, String right) {
        boolean leftPaid = containsAny(left, "已支付", "已付款", "已付清");
        boolean rightPaid = containsAny(right, "已支付", "已付款", "已付清");
        boolean leftUnpaid = containsAny(left, "未支付", "未付款", "未付");
        boolean rightUnpaid = containsAny(right, "未支付", "未付款", "未付");
        return (leftPaid && rightUnpaid) || (rightPaid && leftUnpaid);
    }

    private static boolean isExclusiveAcceptanceStatus(String left, String right) {
        boolean leftOk = containsAny(left, "终验合格", "验收合格", "验收完成");
        boolean rightOk = containsAny(right, "终验合格", "验收合格", "验收完成");
        boolean leftNot = containsAny(left, "未验收", "整改未完成", "验收不合格", "未终验");
        boolean rightNot = containsAny(right, "未验收", "整改未完成", "验收不合格", "未终验");
        return (leftOk && rightNot) || (rightOk && leftNot);
    }

    private static boolean isOcrVariant(String left, String right) {
        String a = left.replaceAll("[\\s，。,.、:：；;]", "");
        String b = right.replaceAll("[\\s，。,.、:：；;]", "");
        if (a.equals(b)) {
            return true;
        }
        if (a.contains(b) || b.contains(a)) {
            int diff = Math.abs(a.length() - b.length());
            return diff <= Math.max(4, Math.min(a.length(), b.length()) / 5);
        }
        return false;
    }

    private static String normalizeValue(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String text, String... markers) {
        for (String m : markers) {
            if (text.contains(m.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String safe(String v) {
        return v == null ? "" : v.toLowerCase(Locale.ROOT);
    }
}
