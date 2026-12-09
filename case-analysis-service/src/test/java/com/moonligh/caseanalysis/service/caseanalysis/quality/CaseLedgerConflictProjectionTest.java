package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseLedgerConflictProjectionTest {

    @Test
    void sameSubjectPredicateDifferentAmountsCreateBidirectionalConflicts() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of(
                "甲公司应支付货款1000元，合同第3.1条，2024-01-01",
                "甲公司应支付货款2000元，合同第3.1条，2024-01-01"));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(org);
        new CaseLedgerProjector().refresh(doc);
        assertEquals(2, doc.getFactLedger().size());
        assertTrue(doc.getFactLedger().get(0).getConflictsWith().contains(doc.getFactLedger().get(1).getFactId()));
        assertTrue(doc.getFactLedger().get(1).getConflictsWith().contains(doc.getFactLedger().get(0).getFactId()));
    }
}
