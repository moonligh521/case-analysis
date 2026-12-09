package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 合同高频争点的确定性 query 模板；CaseQueryComposer 只在 GENERAL 时做字符串格式化。 */
@Component
@RequiredArgsConstructor
public class RuleBasedQueryPlanFactory {

    private final CaseQueryComposer composer;

    public LegalRetrievalPlan create(
            CaseAnalysisSessionDocument doc,
            CaseDisputeItem dispute,
            LegalIssueClassifier.Classification classification) {
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        String type = classification == null ? "GENERAL_CONTRACT" : classification.primaryType();
        plan.setIssueType(type);
        switch (type) {
            case "PAYMENT_CONDITION" -> {
                plan.setLegalQuestion("买卖合同约定第三人付款或付款条件时，交付完成后买方付款义务及条件成就的认定");
                plan.setStatuteQuery("买卖合同 第三人付款 付款条件 价款请求权");
                plan.setCaseQuery("买卖合同约定第三人付款条件；卖方已交付；买方以第三人未付款抗辩支付货款");
                plan.setRequiredLegalElements(List.of("付款条件约定", "交付或验收状态", "第三人付款事实", "债务人是否怠于主张"));
            }
            case "DELIVERY_ACCEPTANCE" -> {
                plan.setLegalQuestion("买卖合同履行中交付、签收、验收及质量异议对价款支付条件的影响");
                plan.setStatuteQuery("买卖合同 交付 签收 验收 质量异议 价款支付条件");
                plan.setCaseQuery("买卖合同 已交付或验收；买方以质量或验收争议拒付货款");
                plan.setRequiredLegalElements(List.of("交付", "验收", "质量异议期限", "付款约定"));
            }
            case "WARRANTY_RETAINAGE" -> {
                plan.setLegalQuestion("买卖合同质保期、尾款支付条件及起算时间的认定");
                plan.setStatuteQuery("买卖合同 质保期 尾款 支付条件 起算");
                plan.setCaseQuery("买卖合同 质保期届满或质量争议；出卖人主张尾款");
                plan.setRequiredLegalElements(List.of("质保约定", "尾款比例", "起算事件", "质量问题"));
            }
            case "DEFAULT_INTEREST" -> {
                plan.setLegalQuestion("买卖合同逾期付款违约金、利息或损失的计算条件与调整规则");
                plan.setStatuteQuery("买卖合同 逾期付款 违约金 利息 损失");
                plan.setCaseQuery("买卖合同 逾期付款；约定违约金或主张利息损失");
                plan.setRequiredLegalElements(List.of("到期日", "违约金约定", "欠付金额", "起算日"));
            }
            case "CONTRACT_TERMINATION" -> {
                plan.setLegalQuestion("合同解除条件、解除通知及解除后的恢复原状和损失责任");
                plan.setStatuteQuery("合同解除 条件 通知 恢复原状 损失");
                plan.setCaseQuery("合同解除 条件或通知争议；当事人主张返还或损失");
                plan.setRequiredLegalElements(List.of("解除事由", "通知", "履行状态", "损失"));
            }
            default -> {
                String title = dispute == null || dispute.getTitle() == null ? "合同争议" : dispute.getTitle().trim();
                plan.setLegalQuestion(title.length() > 180 ? title.substring(0, 180) : title);
                plan.setStatuteQuery(capKeywords(composer.statuteQuery(doc, dispute, null), 8));
                plan.setCaseQuery(composer.similarCaseQuery(doc, dispute));
                plan.setRequiredLegalElements(List.of());
            }
        }
        plan.setMode("RULE_TEMPLATE");
        plan.setNeedsExactArticle(true);
        if (contains(plan.getStatuteQuery(), "买卖") || contains(plan.getCaseQuery(), "买卖")) {
            plan.setPreferredSources(List.of(
                    "中华人民共和国民法典",
                    "最高人民法院关于审理买卖合同纠纷案件适用法律问题的解释"));
        }
        plan.setFactRefs(confirmedFactRefs(doc));
        return plan;
    }

    static List<String> confirmedFactRefs(CaseAnalysisSessionDocument doc) {
        List<String> refs = new ArrayList<>();
        if (doc == null || doc.getOrganize() == null) {
            return refs;
        }
        CaseOrganizeSnapshot organize = doc.getOrganize();
        if (organize.getElements() != null && !organize.getElements().isEmpty()) {
            java.util.Set<String> usablePropositions = organize.getPropositions() == null
                    ? java.util.Set.of()
                    : organize.getPropositions().stream()
                            .filter(java.util.Objects::nonNull)
                            .filter(p -> p.getStatus() == SupportStatus.SUPPORTED
                                    || p.getStatus() == SupportStatus.PARTIALLY_SUPPORTED)
                            .map(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition::getPropositionId)
                            .collect(java.util.stream.Collectors.toSet());
            for (var element : organize.getElements()) {
                if (element == null
                        || (element.getSupportStatus() != SupportStatus.SUPPORTED
                                && element.getSupportStatus() != SupportStatus.PARTIALLY_SUPPORTED)
                        || element.getPropositionIds() == null
                        || element.getPropositionIds().stream().noneMatch(usablePropositions::contains)
                        || element.getSupportingFactIds() == null) {
                    continue;
                }
                for (String ref : element.getSupportingFactIds()) {
                    if (usableFactRef(ref) && !refs.contains(ref)) refs.add(ref);
                }
            }
        }
        return refs;
    }

    private static boolean usableFactRef(String ref) {
        if (!StringUtils.hasText(ref)) {
            return false;
        }
        String t = ref.trim().toUpperCase();
        return !t.startsWith("UNPROVEN") && !t.contains("PARTY_ASSERTION") && !t.contains("产品型号");
    }

    private static boolean contains(String text, String token) {
        return StringUtils.hasText(text) && text.contains(token);
    }

    static String capKeywords(String query, int max) {
        if (!StringUtils.hasText(query) || max <= 0) {
            return query == null ? "" : query;
        }
        String[] parts = query.trim().split("\\s+");
        if (parts.length <= max) {
            return query.trim();
        }
        return String.join(" ", java.util.Arrays.copyOf(parts, max));
    }
}
