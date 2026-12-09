package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeEvidence;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckIds;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class ContractScenarioCapability extends AbstractScenarioCapability {
    @Override public String code() { return "CONTRACT"; }
    @Override public boolean matches(CaseKnowledgeGraph g) {
        String s = source(g); return s.contains("合同") || s.contains("买卖") || s.contains("租赁") || s.contains("借款") || s.contains("服务");
    }
    @Override public List<String> promptOverlays(String nodeCode) { return List.of("WF_OVERLAY_CONTRACT"); }
    @Override public List<String> retrievalFocus(CaseKnowledgeGraph g) { return List.of("合同成立", "履行条件", "交付验收", "付款期限", "违约责任", "损失"); }

    @Override public void enrich(CaseKnowledgeGraph g) {
        boolean ledgerCoversPayment = coversAny(g,
                PendingCheckIds.PROJECT_PAYMENT_97,
                PendingCheckIds.INVOICE_AND_DELIVERY,
                PendingCheckIds.PAID_AMOUNT_FLOW)
                || g.getCapabilityFacts().containsKey(code());
        boolean ledgerCoversAcceptance = coversAny(g,
                PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                PendingCheckIds.RECTIFICATION_AND_QUALITY,
                PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION);

        addElement(g, code(), "合同成立与主体", "主体资格或合同成立不明时，不得直接认定合同约束力。", false, "合同", "签订", "盖章", "协议");
        addElement(g, code(), "履行与交付验收", "履行条件或验收不明时，不得直接认定付款条件成就。",
                !ledgerCoversAcceptance, "交付", "验收", "到货", "履行");
        addElement(g, code(), "付款条件与期限", "付款期限不明时，不得直接认定逾期。",
                !ledgerCoversPayment, "付款", "支付", "价款", "货款", "结算");
        if (g.getCapabilityFacts().containsKey(code())) {
            addElement(g, code(), "付款计划逐期核验", "付款计划已识别时，应逐期分析金额、触发条件、证据与到期状态。",
                    false, "付款", "支付");
        }
        boolean breachNoticeInPlay = shouldCheckBreachNotice(g);
        addElement(g, code(), "违约与通知", "违约行为、催告或解除通知不明时，责任结论应为条件性。",
                breachNoticeInPlay, "催告", "解除通知", "违约通知", "书面通知");
    }

    static boolean shouldCheckBreachNotice(CaseKnowledgeGraph graph) {
        return hasExplicitBreachIssue(graph) || hasNoticeConditionInContract(graph);
    }

    static boolean hasExplicitBreachIssue(CaseKnowledgeGraph graph) {
        if (graph == null) {
            return false;
        }
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(graph.getUserSummary())) {
            sb.append(graph.getUserSummary()).append(' ');
        }
        if (StringUtils.hasText(graph.getAnalysisGoal())) {
            sb.append(graph.getAnalysisGoal()).append(' ');
        }
        if (graph.getClaims() != null) {
            for (String claim : graph.getClaims()) {
                if (StringUtils.hasText(claim)) {
                    sb.append(claim).append(' ');
                }
            }
        }
        return containsAny(sb.toString(),
                "违约", "逾期", "违约金", "利息", "资金占用损失",
                "解除", "催告", "违约通知", "书面通知");
    }

    static boolean hasNoticeConditionInContract(CaseKnowledgeGraph graph) {
        if (graph == null) {
            return false;
        }
        StringBuilder material = new StringBuilder();
        if (graph.getFacts() != null) {
            for (EvidenceFact fact : graph.getFacts()) {
                if (fact == null) {
                    continue;
                }
                String src = fact.getSourceType() == null ? "" : fact.getSourceType().toUpperCase(Locale.ROOT);
                if (StringUtils.hasText(src)
                        && !(src.contains("CONTRACT") || src.contains("MATERIAL"))) {
                    continue;
                }
                if (StringUtils.hasText(fact.getQuote())) {
                    material.append(fact.getQuote()).append(' ');
                }
                if (fact.getValue() != null) {
                    material.append(fact.getValue()).append(' ');
                }
            }
        }
        if (graph.getEvidence() != null) {
            for (KnowledgeEvidence ev : graph.getEvidence()) {
                if (ev == null) {
                    continue;
                }
                if (StringUtils.hasText(ev.getExcerpt())) {
                    material.append(ev.getExcerpt()).append(' ');
                }
                if (StringUtils.hasText(ev.getFileName())) {
                    material.append(ev.getFileName()).append(' ');
                }
            }
        }
        // 合同条款也可能落在用户摘要附带的材料摘录事件中，但不得用“欠款”事件触发
        if (graph.getEvents() != null) {
            for (var event : graph.getEvents()) {
                if (event == null || !StringUtils.hasText(event.getDescription())) {
                    continue;
                }
                String d = event.getDescription();
                if (containsAny(d, "催告后", "通知送达后", "解除通知", "书面通知后", "催告期满")) {
                    material.append(d).append(' ');
                }
            }
        }
        String text = material.toString();
        if (!StringUtils.hasText(text)) {
            return false;
        }
        boolean notice = containsAny(text, "催告", "通知", "送达", "书面告知");
        boolean condition = containsAny(text, "后", "届满", "可以解除", "视为", "期限内");
        return notice && condition;
    }

    private static boolean coversAny(CaseKnowledgeGraph graph, String... checkIds) {
        if (graph == null || graph.getPendingCheckItems() == null) {
            return false;
        }
        for (PendingCheck item : graph.getPendingCheckItems()) {
            if (item == null || item.getCheckId() == null) {
                continue;
            }
            for (String id : checkIds) {
                if (id.equals(item.getCheckId())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String... markers) {
        if (text == null) {
            return false;
        }
        String n = text.toLowerCase(Locale.ROOT);
        for (String m : markers) {
            if (n.contains(m.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
