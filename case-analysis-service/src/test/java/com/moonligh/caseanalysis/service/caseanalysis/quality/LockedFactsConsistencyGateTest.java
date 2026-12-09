package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LockedFactsConsistencyGateTest {

    @Test
    void warnsWhenWarrantyWrittenAsProvenFact() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of("合同分四期付款", "到货验收后质保期届满"));
        LockedFactsView locked = LockedFactsView.from(org);

        CaseAnalysisResults.OpinionBlock opinion = new CaseAnalysisResults.OpinionBlock();
        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("h", "分析");
        sec.put("body", "材料记载质保期已届满，被告应退还质保金。");
        opinion.setSections(new ArrayList<>(List.of(sec)));

        CaseAnalysisResults results = new CaseAnalysisResults();
        results.setOpinion(opinion);

        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setStatus("PASSED");
        guard.setIssues(new ArrayList<>());

        new LockedFactsConsistencyGate(new PaymentConclusionGate()).enforce(results, locked, guard);
        assertTrue(
                guard.getIssues().stream().anyMatch(s -> s.contains("质保")),
                "expected warranty warn");
        assertFalse("FAILED".equalsIgnoreCase(guard.getStatus()));
    }
}
