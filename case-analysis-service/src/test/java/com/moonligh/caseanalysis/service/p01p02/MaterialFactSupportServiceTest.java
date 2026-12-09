package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialFactSupportServiceTest {

    @Test
    void onlyConfirmedFieldsBecomeMaterialSupported() {
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        MaterialFieldCandidate amount = field("c-amount", LegalFieldType.AMOUNT, "1280000", "P0");
        MaterialFieldCandidate party = field("c-party", LegalFieldType.PARTY_NAME, "甲公司", "P0");
        confirm.replaceCandidates("att-1", List.of(amount, party));
        confirm.confirmFile("att-1", "v1", FileRelevance.RELATED, "lawyer", "确认稿");
        confirm.decideField("att-1", "v1", "c-party", FieldConfirmAction.REJECT, null, "无关", "lawyer");

        List<SupportedMaterialFact> facts = confirm.confirmMaterialFacts("att-1", "v1", List.of("c-amount", "c-party"), "lawyer");

        assertEquals(1, facts.size());
        assertEquals("MATERIAL_SUPPORTED", facts.get(0).status());
        assertEquals("1280000", facts.get(0).normalizedValue());
        assertEquals("采购合同.pdf:p.1", facts.get(0).sourceLocator());
        assertEquals(FieldCandidateStatus.REJECTED, confirm.candidates("att-1").stream()
                .filter(c -> "c-party".equals(c.getCandidateId())).findFirst().orElseThrow().getCandidateStatus());
    }

    @Test
    void fileConfirmAdoptsFieldsButDoesNotWriteFactSupportUntilAsked() {
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        confirm.replaceCandidates("att-2", List.of(field("c1", LegalFieldType.AMOUNT, "100", "P0")));
        confirm.confirmFile("att-2", "v1", FileRelevance.RELATED, "lawyer", "确认稿");
        assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, confirm.candidates("att-2").get(0).getCandidateStatus());
        assertTrue(confirm.audits("att-2").stream().noneMatch(a -> "FACT_SUPPORT".equals(a.action())));
        assertEquals(1, confirm.confirmMaterialFacts("att-2", "v1", List.of("c1"), "lawyer").size());
    }

    private static MaterialFieldCandidate field(String id, LegalFieldType type, String value, String priority) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(id);
        c.setAttachmentId("att");
        c.setFileName("采购合同.pdf");
        c.setPageNo(1);
        c.setBlockId("b1");
        c.setFieldType(type);
        c.setRawValue(value);
        c.setNormalizedValue(value);
        c.setQuote("原文 " + value);
        c.setConfidence(0.9);
        c.setReviewPriority(priority);
        c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        return c;
    }
}
