package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.List;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MaterialConfirmationServiceTest {

    private final MaterialConfirmationService service = new MaterialConfirmationService();

    @Test
    void fileConfirmAdoptsRecognizedFieldsByDefault() {
        MaterialFieldCandidate amount = field("c1", LegalFieldType.AMOUNT, "1280000", 0.42, "P0");
        service.replaceCandidates("att-1", List.of(amount));

        MaterialConfirmationSnapshot snap = service.confirmFile(
                "att-1", "v1", FileRelevance.RELATED, "lawyer", "确认稿");

        assertEquals(FileConfirmStatus.FILE_CONFIRMED, snap.fileStatus());
        assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, snap.candidates().get(0).getCandidateStatus());
        assertTrue(snap.canContinue());
        assertEquals("READY", snap.analysisReadiness());
        assertEquals(0, snap.pendingCriticalFields());
        assertFalse(snap.factsProven());
    }

    @Test
    void decideFieldDoesNotThrowWhenMaterialVersionIsNull() {
        MaterialFieldCandidate amount = field("c-null", LegalFieldType.AMOUNT, "100", 0.9, "P0");
        MaterialFieldCandidate party = field("c-null-2", LegalFieldType.PARTY_NAME, "甲公司", 0.8, "P0");
        service.replaceCandidates("att-null", List.of(amount, party));

        service.decideField("att-null", null, "c-null", FieldConfirmAction.CONFIRM, null, null, "lawyer");
        MaterialFieldCandidate second = service.decideField(
                "att-null", null, "c-null-2", FieldConfirmAction.CONFIRM, null, null, "lawyer");

        assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, second.getCandidateStatus());
        assertEquals(2, service.audits("att-null").size());
    }

    @Test
    void fileConfirmLeavesAbsentFieldsPending() {
        MaterialFieldCandidate written = field("c-written", LegalFieldType.PARTY_NAME, "甲公司", 0.9, "P0");
        MaterialFieldCandidate absent = field("c-absent", LegalFieldType.AMOUNT, null, 0.0, "P1");
        absent.setAbsenceReason(FieldAbsenceReason.NOT_WRITTEN);
        absent.setCandidateStatus(FieldCandidateStatus.PENDING_VERIFY);
        service.replaceCandidates("att-absent", List.of(written, absent));

        MaterialConfirmationSnapshot snap = service.confirmFile(
                "att-absent", "v1", FileRelevance.RELATED, "lawyer", "确认稿");

        assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, snap.candidates().stream()
                .filter(c -> "c-written".equals(c.getCandidateId())).findFirst().orElseThrow().getCandidateStatus());
        assertEquals(FieldCandidateStatus.PENDING_VERIFY, snap.candidates().stream()
                .filter(c -> "c-absent".equals(c.getCandidateId())).findFirst().orElseThrow().getCandidateStatus());
        assertEquals(1, snap.pendingCriticalFields());
        assertEquals("READY_WITH_RISK", snap.analysisReadiness());
    }

    @Test
    void fieldActionsAndAuditAreIdempotentPerAttachmentVersion() {
        MaterialFieldCandidate party = field("c2", LegalFieldType.PARTY_NAME, "甲公司", 0.7, "P0");
        service.replaceCandidates("att-1", List.of(party));
        service.confirmFile("att-1", "v1", FileRelevance.RELATED, "lawyer", "确认稿");

        service.decideField("att-1", "v1", "c2", FieldConfirmAction.CORRECT_AND_CONFIRM,
                "合肥青梅科技有限公司", "OCR 主体残缺", "lawyer");
        service.decideField("att-1", "v1", "c2", FieldConfirmAction.CORRECT_AND_CONFIRM,
                "合肥青梅科技有限公司", "OCR 主体残缺", "lawyer");

        MaterialFieldCandidate updated = service.snapshot("att-1", "v1").candidates().get(0);
        assertEquals(FieldCandidateStatus.USER_CORRECTED, updated.getCandidateStatus());
        assertEquals("合肥青梅科技有限公司", updated.getNormalizedValue());
        assertEquals("甲公司", updated.getRawValue());
        assertEquals(1, service.audits("att-1").stream().filter(a -> "c2".equals(a.candidateId())).count());
    }

    @Test
    void skipKeepsPendingAndExcludeRemovesFileFromAnalysisInput() {
        MaterialFieldCandidate amount = field("c3", LegalFieldType.AMOUNT, "100", 0.9, "P0");
        service.replaceCandidates("att-2", List.of(amount));
        service.confirmFile("att-2", "v2", FileRelevance.RELATED, "lawyer", "确认稿");
        service.decideField("att-2", "v2", "c3", FieldConfirmAction.SKIP, null, "暂不确认", "lawyer");

        assertEquals(FieldCandidateStatus.PENDING_VERIFY, service.snapshot("att-2", "v2").candidates().get(0).getCandidateStatus());

        MaterialConfirmationSnapshot excluded = service.confirmFile(
                "att-2", "v3", FileRelevance.EXCLUDED, "lawyer", "确认稿");
        assertEquals(FileConfirmStatus.REJECTED, excluded.fileStatus());
        assertTrue(excluded.canContinue());
        assertTrue(excluded.excludedFromAnalysis());
    }

    @Test
    void latestSelectionChangesFromRelatedToExcluded() {
        service.confirmFile("att-1", "v1", FileRelevance.RELATED, "lawyer", "确认稿");
        service.confirmFile("att-1", "v2", FileRelevance.EXCLUDED, "lawyer", "");

        var selection = service.latestSelection("att-1");

        assertEquals("EXCLUDED", selection.relevance());
        assertTrue(selection.excluded());
        assertEquals("v2", selection.materialVersion());
    }

    @Test
    void latestSelectionUsesTimestampAndAuditIdInsteadOfStoreOrder() {
        MaterialConfirmationStore unordered = org.mockito.Mockito.mock(MaterialConfirmationStore.class);
        var excluded = new MaterialConfirmationAudit(
                "z2", "att", "v2", null, "lawyer", Instant.parse("2026-01-02T00:00:00Z"),
                "FILE_EXCLUDE", null, null, null, 1);
        var related = new MaterialConfirmationAudit(
                "a1", "att", "v1", null, "lawyer", Instant.parse("2026-01-01T00:00:00Z"),
                "FILE_CONFIRM", null, null, null, 1);
        org.mockito.Mockito.when(unordered.loadAudits("att")).thenReturn(List.of(excluded, related));

        var selection = new MaterialConfirmationService(unordered).latestSelection("att");

        assertTrue(selection.excluded());
        assertEquals("v2", selection.materialVersion());
    }

    private static MaterialFieldCandidate field(
            String id, LegalFieldType type, String value, double confidence, String priority) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(id);
        c.setAttachmentId("att");
        c.setFieldType(type);
        c.setRawValue(value);
        c.setNormalizedValue(value);
        c.setConfidence(confidence);
        c.setReviewPriority(priority);
        c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        return c;
    }
}
