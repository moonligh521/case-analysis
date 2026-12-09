package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExtendFallbackTest {

    @Test
    void fillsExtendWhenShell() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.setExtend(new CaseAnalysisResults.ExtendBlock());
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setTitle("项目方未付款抗辩能否对抗付款请求");
        assertTrue(new ExtendFallback().applyIfShell(results, organize, List.of(dispute)));
        assertFalse(ExtendFallback.isExtendShell(results.getExtend()));
        assertFalse(results.getExtend().getItems().isEmpty());
    }
}
