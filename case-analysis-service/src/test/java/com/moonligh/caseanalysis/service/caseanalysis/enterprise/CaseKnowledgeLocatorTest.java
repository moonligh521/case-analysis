package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseKnowledgeLocatorTest {

    private final CaseKnowledgeProjector projector = new CaseKnowledgeProjector(new FactCompletenessProfiler());

    @Test
    void materialFactsNeverLoseLocatorAndNeverUpgradeFromFileConfirm() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        CaseFact cf = new CaseFact();
        cf.setCaseFactId("CF-1");
        cf.setProposition("合同总价128万元");
        cf.setSourceType("MATERIAL");
        cf.setStatus("PENDING_VERIFY");
        cf.setSourceLocator(null);
        CaseFactEvidenceRef ref = new CaseFactEvidenceRef();
        ref.setAttachmentId("att-1");
        ref.setFileName("采购合同.pdf");
        ref.setPageNo(3);
        ref.setBlockId("b-9");
        ref.setQuote("合同总价人民币1,280,000元");
        ref.setRelation("SUPPORT");
        ref.setValidationStatus("PENDING_VERIFY");
        cf.getEvidenceRefs().add(ref);
        organize.setCaseFacts(List.of(cf));

        var graph = projector.project("case-1", null, organize);
        EvidenceFact fact = graph.getFacts().stream()
                .filter(f -> "CF-1".equals(f.getCaseFactId()))
                .findFirst()
                .orElseThrow();

        assertEquals("采购合同.pdf:p.3", fact.getSourceLocator());
        assertEquals("合同总价人民币1,280,000元", fact.getQuote());
        assertEquals(KnowledgeStatus.PENDING_VERIFY, fact.getStatus());
        assertFalse(graph.getFacts().stream().anyMatch(f ->
                "MATERIAL".equals(f.getSourceType()) && f.getStatus() == KnowledgeStatus.CONFIRMED));
        assertTrue(fact.getEvidenceRefs().get(0).getAttachmentId().equals("att-1"));
    }
}
