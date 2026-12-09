package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryMaterialConfirmationStoreTest {

    @Test
    void persistsCandidatesQualitiesAndAudits() {
        MaterialConfirmationStore store = new InMemoryMaterialConfirmationStore();
        MaterialConfirmationService service = new MaterialConfirmationService(store);
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId("c1");
        c.setFieldType(LegalFieldType.AMOUNT);
        c.setRawValue("100");
        c.setNormalizedValue("100");
        c.setReviewPriority("P0");
        c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        service.replaceCandidates("att-db", List.of(c));
        service.replacePageQualities("att-db", List.of(MaterialPageQuality.of(
                "att-db", 1, PageUsability.READABLE, 0.9, 0.9, List.of(), 2, "NONE", "h1")));
        service.confirmFile("att-db", "v1", FileRelevance.RELATED, "lawyer", "稿");

        MaterialConfirmationService reloaded = new MaterialConfirmationService(store);
        assertEquals(1, reloaded.candidates("att-db").size());
        assertEquals(1, reloaded.pageQualities("att-db").size());
        assertEquals(1, reloaded.audits("att-db").size());
        assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, reloaded.candidates("att-db").get(0).getCandidateStatus());
    }
}
