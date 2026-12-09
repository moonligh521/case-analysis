package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PartyIdentityVerificationTest {

    private final PartyIdentityVerification v = new PartyIdentityVerification();

    @Test
    void writesPendingResolutionAndCheckWithoutMerging() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("苏州某某有限公司"));
        organize.setPendingCheckItems(new ArrayList<>());

        var result = v.verifyAndPersist(doc, organize, List.of("苏州创科有限公司"));

        assertEquals(1, result.createdTaskCount());
        assertEquals(PartyVerificationStatus.PENDING_MANUAL, result.tasks().get(0).getStatus());
        assertTrue(StringUtilsHasText(result.tasks().get(0).getIdempotencyKey()));
    }

    @Test
    void sameCandidateFromThreeSourcesMergesIntoOneTask() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s-merge");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("苏州某某有限公司"));
        organize.setPendingCheckItems(new ArrayList<>());

        var first = v.verifyAndPersist(
                doc, organize, List.of("苏州创科有限公司"), List.of("att-contract"), List.of("fact-1"));
        assertEquals(1, first.createdTaskCount());
        assertEquals(1, first.activeTaskCount());

        var second = v.verifyAndPersist(
                doc, organize, List.of("苏州创科有限公司"), List.of("att-acceptance"), List.of("fact-2"));
        assertEquals(0, second.createdTaskCount());
        assertEquals(1, second.mergedTaskCount());
        assertEquals(1, second.activeTaskCount());

        var third = v.verifyAndPersist(
                doc, organize, List.of("苏州创科"), List.of("att-demand"), List.of("fact-3"));
        // 苏州创科 vs 苏州创科有限公司 normalize 后同键
        assertEquals(1, third.activeTaskCount());

        var task = doc.getPartyIdentityTasks().stream()
                .filter(t -> t.getStatus() == PartyVerificationStatus.PENDING_MANUAL)
                .findFirst()
                .orElseThrow();
        assertTrue(task.getEvidenceIds().contains("att-contract"));
        assertTrue(task.getEvidenceIds().contains("att-acceptance"));
        assertTrue(task.getEvidenceIds().size() >= 2);
        assertTrue(task.getFactIds().contains("fact-1"));
        assertTrue(task.getFactIds().contains("fact-2"));
    }

    @Test
    void differentCandidatesRemainSeparate() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s-diff");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("甲方公司"));
        organize.setDefendants(List.of("乙方公司"));
        organize.setPendingCheckItems(new ArrayList<>());

        var r = v.verifyAndPersist(
                doc,
                organize,
                List.of("苏州有限公司", "合肥有限公司"),
                List.of("a1", "a2"),
                List.of());
        assertEquals(2, r.activeTaskCount());
        assertEquals(2, r.createdTaskCount());
    }

    @Test
    void verifySameStopsBlockingSameKey() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s3");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("苏州某某有限公司"));
        organize.setPendingCheckItems(new ArrayList<>());
        var created = v.verifyAndPersist(doc, organize, List.of("苏州创科有限公司"));
        String taskId = created.tasks().get(0).getTaskId();

        v.resolve(doc, taskId, "VERIFY_SAME", "tester", "同主体", List.of("att-1"));
        assertEquals(PartyVerificationStatus.VERIFIED_SAME, doc.getPartyIdentityTasks().get(0).getStatus());

        var again = v.verifyAndPersist(doc, organize, List.of("苏州创科有限公司"));
        assertEquals(0, again.createdTaskCount());
        assertEquals(0, again.activeTaskCount());
    }

    @Test
    void verifySameWithoutKnownPartySurvivesRevisionChange() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s-empty-known");
        doc.setOrganizeRev(1L);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("代理苏州某公司"));
        organize.setPendingCheckItems(new ArrayList<>());

        var created = v.verifyAndPersist(doc, organize, List.of("苏州有限公司"));
        assertEquals(1, created.createdTaskCount());
        String taskId = created.tasks().get(0).getTaskId();
        v.resolve(doc, taskId, "VERIFY_SAME", "tester", "OCR碎片名确认", List.of("att-1"));
        assertTrue(doc.getPartyResolutions().stream().anyMatch(p -> "PROVEN".equals(p.getStatus())));

        doc.setOrganizeRev(2L);
        var again = v.verifyAndPersist(doc, organize, List.of("苏州有限公司"));
        assertEquals(0, again.createdTaskCount());
        assertEquals(0, again.activeTaskCount());
    }

    private static boolean StringUtilsHasText(String s) {
        return s != null && !s.isBlank();
    }
}
