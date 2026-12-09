package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.EvidenceStatus;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.PaymentConditionProfile;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 由争点画像确定性生成 P04 候选，不调用模型。 */
@Component
public class DeterministicDisputeCandidateFactory {

    public List<CaseDisputeItem> create(ContractIssueProfile profile, LegalResearchSnapshot snapshot) {
        List<CaseDisputeItem> out = new ArrayList<>();
        if (profile == null || profile.issueTypes() == null) {
            return out;
        }
        Set<ContractIssueType> types = new LinkedHashSet<>(profile.issueTypes());
        for (ContractIssueType type : types) {
            CaseDisputeItem item = new CaseDisputeItem();
            item.setId("D-" + type.name() + "-" + shortId());
            item.setDisputeType("FACT");
            item.setTitle(titleFor(type, profile));
            item.setFactBasis(factBasisFor(type, profile, snapshot));
            item.setRetrievalQuery(queryFor(type, snapshot));
            item.setDescriptionStatus("EMPTY");
            out.add(item);
        }
        if (out.isEmpty()) {
            CaseDisputeItem fallback = new CaseDisputeItem();
            fallback.setId("D-FALLBACK-" + shortId());
            fallback.setDisputeType("FACT");
            fallback.setTitle("合同价款支付条件是否成就及补证范围");
            fallback.setFactBasis("请结合付款账本与待核项逐期核验，不得因欠款主张推定全部到期。");
            fallback.setDescriptionStatus("EMPTY");
            out.add(fallback);
        }
        return out;
    }

    private static String titleFor(ContractIssueType type, ContractIssueProfile profile) {
        return switch (type) {
            case PRICE_PAYMENT_DUE -> hasUnprovenPayment(profile)
                    ? "相应分期价款付款条件是否成就"
                    : "合同价款支付条件与已付款核销";
            case DELIVERY_ACCEPTANCE -> "交付/验收条件是否成就（含终验与关联验收分层）";
            case THIRD_PARTY_PAYMENT_CONDITION -> "第三方回款约定能否作为付款抗辩";
            case WARRANTY_RETENTION -> "终验与质保金条件是否成就";
            case QUALITY_DEFECT -> "质量缺陷、整改与价款影响";
            case DEFAULT_NOTICE -> "违约责任与催告/通知要件是否具备";
        };
    }

    private static String factBasisFor(
            ContractIssueType type, ContractIssueProfile profile, LegalResearchSnapshot snapshot) {
        StringBuilder sb = new StringBuilder();
        if (type == ContractIssueType.PRICE_PAYMENT_DUE && profile.paymentConditions() != null) {
            for (PaymentConditionProfile p : profile.paymentConditions()) {
                sb.append("期次").append(p.phaseId()).append("：条件=")
                        .append(p.conditionStatus()).append("；已付=")
                        .append(p.paidStatus()).append("。");
            }
        }
        if (profile.pendingCheckIds() != null && !profile.pendingCheckIds().isEmpty()) {
            sb.append("待核：").append(String.join("、", profile.pendingCheckIds())).append("。");
        }
        ResolvedIssueRule rule = findRule(type, snapshot);
        if (rule != null && rule.conclusionGuards() != null) {
            sb.append("结论限制：").append(String.join(",", rule.conclusionGuards())).append("。");
        }
        if (!StringUtils.hasText(sb)) {
            sb.append("依据案情梳理与结构化待核项审查该争点要件。");
        }
        return sb.toString();
    }

    private static String queryFor(ContractIssueType type, LegalResearchSnapshot snapshot) {
        ResolvedIssueRule rule = findRule(type, snapshot);
        if (rule == null || rule.citations() == null || rule.citations().isEmpty()) {
            return type.name();
        }
        StringBuilder sb = new StringBuilder();
        for (AuthorityCitation c : rule.citations()) {
            if (c.level() != null && c.level().name().startsWith("A_")) {
                sb.append(c.citationText()).append(' ');
            }
        }
        return sb.toString().trim();
    }

    private static ResolvedIssueRule findRule(ContractIssueType type, LegalResearchSnapshot snapshot) {
        if (snapshot == null || snapshot.resolvedRules() == null) {
            return null;
        }
        for (ResolvedIssueRule rule : snapshot.resolvedRules()) {
            if (rule != null && rule.issueType() == type) {
                return rule;
            }
        }
        return null;
    }

    private static boolean hasUnprovenPayment(ContractIssueProfile profile) {
        if (profile.paymentConditions() == null) {
            return false;
        }
        return profile.paymentConditions().stream()
                .anyMatch(p -> p.conditionStatus() == EvidenceStatus.UNPROVEN
                        || p.paidStatus() == EvidenceStatus.UNPROVEN);
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
