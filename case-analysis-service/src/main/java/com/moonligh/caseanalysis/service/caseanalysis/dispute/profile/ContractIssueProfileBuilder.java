package com.moonligh.caseanalysis.service.caseanalysis.dispute.profile;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckIds;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 仅从 P03 冻结快照构建争点画像；不读模型自由文本，不调用 MCP。
 */
@Component
public class ContractIssueProfileBuilder {

    private static final Pattern MATERIAL = Pattern.compile("\\[材料:([^\\]·]+)(?:\\s*·\\s*p\\.(\\d+))?]");

    public ContractIssueProfile build(CaseOrganizeSnapshot organize, CaseSyncSnapshot sync) {
        if (organize == null) {
            return ContractIssueProfile.empty(UUID.randomUUID().toString().replace("-", ""));
        }
        Set<String> pendingIds = new LinkedHashSet<>();
        if (organize.getPendingCheckItems() != null) {
            for (PendingCheck item : organize.getPendingCheckItems()) {
                if (item != null && StringUtils.hasText(item.getCheckId())) {
                    pendingIds.add(item.getCheckId());
                }
            }
        }
        Set<ContractIssueType> types = new LinkedHashSet<>();
        Set<EvidenceStatus> statuses = new LinkedHashSet<>();
        List<PaymentConditionProfile> payments = new ArrayList<>();

        if (organize.getPaymentPhases() != null && !organize.getPaymentPhases().isEmpty()) {
            types.add(ContractIssueType.PRICE_PAYMENT_DUE);
            for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
                if (phase == null) {
                    continue;
                }
                EvidenceStatus cond = mapCondition(phase.getConditionStatus());
                EvidenceStatus paid = mapPaid(phase.getClaimStatus(), phase.getStatus());
                statuses.add(cond);
                statuses.add(paid);
                payments.add(new PaymentConditionProfile(
                        phase.getPhase(),
                        firstNonBlank(phase.getAmount(), phase.getRatio()),
                        phase.getConditions(),
                        cond,
                        paid));
            }
        }

        if (pendingIds.contains(PendingCheckIds.PROJECT_PAYMENT_97)
                || textHas(organize, sync, "项目方", "背靠背", "97%")) {
            types.add(ContractIssueType.THIRD_PARTY_PAYMENT_CONDITION);
            statuses.add(EvidenceStatus.UNPROVEN);
        }
        if (pendingIds.contains(PendingCheckIds.FINAL_ACCEPTANCE_REPORT)
                || pendingIds.contains(PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION)
                || textHas(organize, sync, "验收", "终验", "到货", "初验")) {
            types.add(ContractIssueType.DELIVERY_ACCEPTANCE);
            statuses.add(EvidenceStatus.UNPROVEN);
        }
        if (pendingIds.contains(PendingCheckIds.RECTIFICATION_AND_QUALITY)
                || textHas(organize, sync, "质保", "整改", "质量异议")) {
            types.add(ContractIssueType.QUALITY_DEFECT);
            types.add(ContractIssueType.WARRANTY_RETENTION);
            statuses.add(EvidenceStatus.UNPROVEN);
        }
        if (pendingIds.contains(PendingCheckIds.INVOICE_AND_DELIVERY)
                || pendingIds.contains(PendingCheckIds.PAID_AMOUNT_FLOW)) {
            types.add(ContractIssueType.PRICE_PAYMENT_DUE);
            statuses.add(EvidenceStatus.UNPROVEN);
        }
        if (textHas(organize, sync, "违约金", "逾期", "催告", "解除", "资金占用")) {
            types.add(ContractIssueType.DEFAULT_NOTICE);
        }

        if (types.isEmpty() && (hasClaims(organize) || StringUtils.hasText(syncSummary(sync)))) {
            types.add(ContractIssueType.PRICE_PAYMENT_DUE);
            statuses.add(EvidenceStatus.UNPROVEN);
        }

        List<FactAnchor> anchors = buildAnchors(organize);
        boolean special = detectSpecialResearch(organize, sync);
        String contractType = inferContractType(organize, sync);
        return new ContractIssueProfile(
                UUID.randomUUID().toString().replace("-", ""),
                contractType,
                types,
                payments,
                statuses,
                pendingIds,
                anchors,
                special);
    }

    private static List<FactAnchor> buildAnchors(CaseOrganizeSnapshot organize) {
        List<FactAnchor> out = new ArrayList<>();
        if (organize.getFacts() == null) {
            return out;
        }
        int i = 0;
        for (String fact : organize.getFacts()) {
            if (!StringUtils.hasText(fact)) {
                continue;
            }
            i++;
            String id = "F" + String.format("%02d", i);
            String sourceKind = "UNKNOWN";
            String material = null;
            Integer page = null;
            if (fact.contains("[用户陈述]")) {
                sourceKind = "USER";
            }
            Matcher m = MATERIAL.matcher(fact);
            if (m.find()) {
                sourceKind = "MATERIAL";
                material = m.group(1) == null ? null : m.group(1).trim();
                if (m.group(2) != null) {
                    page = Integer.parseInt(m.group(2));
                }
            }
            out.add(new FactAnchor(id, fact.trim(), sourceKind, material, page));
            if (out.size() >= 40) {
                break;
            }
        }
        return out;
    }

    private static boolean detectSpecialResearch(CaseOrganizeSnapshot organize, CaseSyncSnapshot sync) {
        return textHas(organize, sync, "涉外", "破产", "仲裁", "行政许可", "税务", "融资租赁特殊监管");
    }

    private static String inferContractType(CaseOrganizeSnapshot organize, CaseSyncSnapshot sync) {
        String blob = blob(organize, sync).toLowerCase(Locale.ROOT);
        if (blob.contains("建设工程") || blob.contains("施工")) {
            return "CONSTRUCTION";
        }
        if (blob.contains("承揽")) {
            return "WORK";
        }
        if (blob.contains("租赁")) {
            return "LEASE";
        }
        if (blob.contains("服务") || blob.contains("委托")) {
            return "SERVICE";
        }
        if (blob.contains("买卖") || blob.contains("采购")) {
            return "SALE";
        }
        return "GENERAL_CONTRACT";
    }

    private static EvidenceStatus mapCondition(String status) {
        if (!StringUtils.hasText(status)) {
            return EvidenceStatus.UNKNOWN;
        }
        String s = status.trim().toUpperCase(Locale.ROOT);
        if ("UNPROVEN".equals(s) || s.contains("TO_VERIFY") || "CLAIM".equals(s)) {
            return EvidenceStatus.UNPROVEN;
        }
        if ("PROVEN".equals(s) || "CONFIRMED".equals(s)) {
            return EvidenceStatus.PROVEN;
        }
        if (s.contains("UNPROVEN")) {
            return EvidenceStatus.UNPROVEN;
        }
        if (s.contains("PROVEN") || s.contains("CONFIRMED")) {
            return EvidenceStatus.PROVEN;
        }
        return EvidenceStatus.UNKNOWN;
    }

    private static EvidenceStatus mapPaid(String claimStatus, String status) {
        if (StringUtils.hasText(claimStatus) && claimStatus.toUpperCase(Locale.ROOT).contains("DUE")) {
            return EvidenceStatus.UNPROVEN;
        }
        return mapCondition(status);
    }

    private static boolean textHas(CaseOrganizeSnapshot organize, CaseSyncSnapshot sync, String... markers) {
        String blob = blob(organize, sync);
        for (String m : markers) {
            if (blob.contains(m)) {
                return true;
            }
        }
        return false;
    }

    private static String blob(CaseOrganizeSnapshot organize, CaseSyncSnapshot sync) {
        StringBuilder sb = new StringBuilder();
        sb.append(syncSummary(sync)).append(' ');
        if (organize.getCauseOfAction() != null) {
            sb.append(organize.getCauseOfAction()).append(' ');
        }
        if (organize.getClaims() != null) {
            organize.getClaims().forEach(c -> sb.append(c).append(' '));
        }
        if (organize.getPendingChecks() != null) {
            organize.getPendingChecks().forEach(c -> sb.append(c).append(' '));
        }
        if (organize.getPendingCheckItems() != null) {
            for (PendingCheck p : organize.getPendingCheckItems()) {
                if (p != null) {
                    sb.append(p.getMessage()).append(' ');
                }
            }
        }
        return sb.toString();
    }

    private static String syncSummary(CaseSyncSnapshot sync) {
        return sync == null || sync.getSummary() == null ? "" : sync.getSummary();
    }

    private static boolean hasClaims(CaseOrganizeSnapshot organize) {
        return organize.getClaims() != null && organize.getClaims().stream().anyMatch(StringUtils::hasText);
    }

    private static String firstNonBlank(String a, String b) {
        if (StringUtils.hasText(a)) {
            return a;
        }
        return b;
    }
}
