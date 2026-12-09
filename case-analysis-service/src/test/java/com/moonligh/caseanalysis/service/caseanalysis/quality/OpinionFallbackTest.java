package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpinionFallbackTest {

    private final OpinionFallback fallback = new OpinionFallback();

    @Test
    void fillsDeterministicTemplateWhenShellAndPhasesExist() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setTitle("法律意见");
        results.getOpinion().setSections(List.of(Map.of("body", CaseAnalysisResults.AI_DISCLAIMER)));

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setSource("采购合同.pdf:p.3");
        organize.setPaymentPhases(List.of(phase));

        DocumentPanelItem statute = DocumentPanelItem.statute("中华人民共和国民法典", "第526条", "", "");
        statute.setRetrievalHitId("run-1:law-0");

        assertTrue(fallback.applyIfShell(results, organize, List.of(statute)));
        assertFalse(MinimumDeliverableGate.isOpinionShell(results.getOpinion(), organize));
        assertTrue(results.getOpinion().getSections().get(0).get("heading").toString().contains("3.1"));
    }
}
