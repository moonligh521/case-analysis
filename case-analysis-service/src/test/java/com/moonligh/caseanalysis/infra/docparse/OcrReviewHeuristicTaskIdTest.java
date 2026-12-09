package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OcrReviewHeuristicTaskIdTest {

    @Test
    void heuristicTaskIdFitsMysqlVarchar64() {
        String attachmentId = "eeb6c1874cfe4048b05e509711cf0139";
        String id = OcrReviewService.heuristicTaskId(attachmentId, 14, "PARTY_OR_CONTACT_INCOMPLETE");
        assertTrue(id.length() <= 64, id);
        assertEquals("rh_eeb6c1874cfe_14_PCI", id);
    }

    @Test
    void heuristicTaskIdStableForSameInputs() {
        String a = OcrReviewService.heuristicTaskId("abc", 1, "UNREADABLE_PAGE");
        String b = OcrReviewService.heuristicTaskId("abc", 1, "UNREADABLE_PAGE");
        assertEquals(a, b);
        assertEquals("rh_abc_1_URP", a);
    }
}
