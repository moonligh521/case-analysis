package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class FactConflictResolverTest {

    private final FactConflictResolver resolver = new FactConflictResolver();

    private static EvidenceFact fact(String id, String type, String value, String locator) {
        EvidenceFact f = new EvidenceFact();
        f.setId(id);
        f.setType(type);
        f.setValue(value);
        f.setSourceLocator(locator);
        f.setQuote(value);
        f.setSourceType("MATERIAL");
        f.setStatus(KnowledgeStatus.CONFIRMED);
        return f;
    }

    @Test
    void arrivalAndGeneralContractAcceptanceDoNotConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.getFacts().add(fact("F1", "ACCEPTANCE", "到货验收完成", "到货单.pdf p.1"));
        graph.getFacts().add(fact("F2", "ACCEPTANCE", "总包验收存在整改事项", "验收材料.pdf p.1"));
        resolver.resolve(graph);
        assertThat(graph.getPendingCheckItems()).noneMatch(p -> "CONFLICT".equals(p.getKind()));
    }

    @Test
    void preliminaryAndFinalAcceptanceDoNotConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.getFacts().add(fact("F1", "ACCEPTANCE", "初验合格", "合同.pdf p.2"));
        graph.getFacts().add(fact("F2", "ACCEPTANCE", "终验条款待成就", "合同.pdf p.3"));
        resolver.resolve(graph);
        assertThat(graph.getPendingCheckItems()).noneMatch(p -> "CONFLICT".equals(p.getKind()));
    }

    @Test
    void differentPaidAmountsWithAnchorsCreateConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.getFacts().add(fact("F1", "PAYMENT", "phase=3.1 已付款金额80万", "流水A.pdf p.1"));
        graph.getFacts().add(fact("F2", "PAYMENT", "phase=3.1 已付款金额100万", "流水B.pdf p.1"));
        resolver.resolve(graph);
        List<PendingCheck> conflicts = graph.getPendingCheckItems().stream()
                .filter(p -> "CONFLICT".equals(p.getKind()))
                .toList();
        assertThat(conflicts).isNotEmpty();
        assertThat(conflicts.get(0).getAnchors()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(conflicts.get(0).getConflictField()).isNotBlank();
        assertThat(conflicts.get(0).getMessage()).doesNotContain("F1").doesNotContain("F2");
    }

    @Test
    void differentContractAmountsCreateConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.getFacts().add(fact("F1", "CONTRACT_PRICE", "合同金额100万", "合同A.pdf p.1"));
        graph.getFacts().add(fact("F2", "CONTRACT_PRICE", "合同金额120万", "合同B.pdf p.1"));
        resolver.resolve(graph);
        assertThat(graph.getPendingCheckItems()).anyMatch(p -> "CONFLICT".equals(p.getKind()));
    }

    @Test
    void samePaymentClauseDifferentWordingDoesNotConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.getFacts().add(fact("F1", "PAYMENT", "合同第3.3条约定项目方支付后付款", "合同.pdf p.3"));
        graph.getFacts().add(fact("F2", "PAYMENT", "第3.3条：项目方付款后支付货款", "合同副本.pdf p.3"));
        resolver.resolve(graph);
        assertThat(graph.getPendingCheckItems()).noneMatch(p -> "CONFLICT".equals(p.getKind()));
    }

    @Test
    void missingAnchorDoesNotCreateConflict() {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        EvidenceFact a = fact("F1", "CONTRACT_PRICE", "合同金额100万", null);
        a.setSourceLocator(null);
        a.setQuote(null);
        EvidenceFact b = fact("F2", "CONTRACT_PRICE", "合同金额120万", "合同B.pdf p.1");
        graph.getFacts().add(a);
        graph.getFacts().add(b);
        resolver.resolve(graph);
        assertThat(graph.getPendingCheckItems()).noneMatch(p -> "CONFLICT".equals(p.getKind()));
    }
}
