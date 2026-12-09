package com.moonligh.caseanalysis.service.caseanalysis.projection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.BurdenParty;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ProofStrength;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

public class EvidenceMatrixProjectorTest {

    @Test
    void createsExactlyOnePropositionSpecificRowWithCanonicalBurdenAndStrength() {
        CaseAnalysisSessionDocument doc = document();

        var context = IssueConclusionProjectionContext.from(doc);
        var rows = new EvidenceMatrixProjector().project(context);

        assertEquals(2, rows.size());
        assertEquals("prop-strong", rows.get(0).getPropositionId());
        assertEquals(BurdenParty.OUR_SIDE, rows.get(0).getBurdenParty());
        assertEquals(List.of("ev-support"), rows.get(0).getEvidenceIds());
        assertEquals(List.of("ev-adverse"), rows.get(0).getAdverseEvidenceIds());
        assertEquals(ProofStrength.STRONG, rows.get(0).getProofStrength());
        assertEquals(ProofStrength.WEAK, rows.get(1).getProofStrength());
        assertNotEquals(rows.get(0).getProofStrength(), rows.get(1).getProofStrength());
        rows.forEach(row -> {
            assertEquals("session-1", row.getSessionId());
            assertEquals("7", row.getRevision());
            assertTrue(!row.getSourceRefs().isEmpty());
            assertTrue(row.getSourceRefs().stream().allMatch(ref -> ref.quote() == null));
        });
    }

    @Test
    void aggregatesEveryElementGapForItsOwnProposition() {
        CaseAnalysisSessionDocument doc = document();
        AnalysisElement first = doc.getOrganize().getElements().get(0);
        first.setPropositionIds(List.of("prop-strong"));
        first.setMissingFactQuestions(List.of("验收单真实性？"));
        AnalysisElement second = new AnalysisElement();
        second.setElementId("element-2");
        second.setPropositionIds(List.of("prop-strong"));
        second.setMissingFactQuestions(List.of("发票是否送达？"));
        second.setSessionId("session-1");
        second.setRevision("3");
        second.setSourceRefs(List.of(source("element-2", "raw")));
        doc.getOrganize().setElements(List.of(first, second));

        var rows = new EvidenceMatrixProjector().project(IssueConclusionProjectionContext.from(doc));

        assertTrue(rows.get(0).getGap().contains("验收单真实性"));
        assertTrue(rows.get(0).getGap().contains("发票是否送达"));
        assertTrue(rows.get(0).getAction().contains("element-1"));
        assertTrue(rows.get(0).getAction().contains("element-2"));
        assertTrue(rows.get(1).getGap().contains("无关联要件"));
    }

    @Test
    void failsClosedAndListsEveryUnresolvedEvidenceReference() {
        CaseAnalysisSessionDocument doc = document();
        doc.getOrganize().getPropositions().get(0).setEvidenceIds(List.of("missing-support"));
        doc.getOrganize().getPropositions().get(0).setAdverseFactIds(List.of("missing-adverse"));

        IllegalStateException error = assertThrows(
                IllegalStateException.class, () -> IssueConclusionProjectionContext.from(doc));

        assertTrue(error.getMessage().startsWith("STALE_RESULT:"));
        assertTrue(error.getMessage().contains("missing-support"));
        assertTrue(error.getMessage().contains("missing-adverse"));
    }

    public static CaseAnalysisSessionDocument document() {
        AnalysisProposition strong = proposition(
                "prop-strong", BurdenParty.OUR_SIDE, ProofStrength.STRONG,
                List.of("ev-support"), List.of("ev-adverse"));
        AnalysisProposition weak = proposition(
                "prop-weak", BurdenParty.OTHER_SIDE, ProofStrength.WEAK,
                List.of("ev-weak"), List.of());

        AnalysisElement element = new AnalysisElement();
        element.setElementId("element-1");
        element.setPropositionIds(List.of("prop-strong", "prop-weak"));
        element.setRevision("3");
        element.setSessionId("session-1");
        element.setSourceRefs(List.of(source("element-1", "不得进入投影的原文")));

        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId("issue-1");
        issue.setTitle("价款请求是否成立");
        issue.setElementIds(List.of("element-1"));
        issue.setRevision("7");
        issue.setSessionId("session-1");
        issue.setSourceRefs(List.of(source("issue-1", "不得进入投影的原文")));

        IssueConclusion conclusion = new IssueConclusion();
        conclusion.setIssueId("issue-1");
        conclusion.setConclusionType(IssueConclusion.ConclusionType.CONDITIONAL);
        conclusion.setConclusion("付款请求以验收事实查明为条件");
        conclusion.setSupportingElementIds(List.of("element-1"));
        conclusion.setConditions(List.of("核验验收记录"));
        conclusion.setPartyArguments(java.util.Map.of(
                "CLAIMANT", "已经验收", "RESPONDENT", "验收未完成"));
        conclusion.setNextActions(List.of("调取验收记录"));
        conclusion.setSessionId("session-1");
        conclusion.setRevision("7");
        conclusion.setSourceRefs(List.of(source("issue-1", "原始材料全文不得进入结果上下文")));

        EvidenceSnapshot snapshot = new EvidenceSnapshot();
        snapshot.setSnapshotId("snapshot-1");
        snapshot.setSessionId("session-1");
        snapshot.setSourceRevision("3");
        snapshot.setHash("content-hash");
        snapshot.setEvidence(List.of(
                evidence("ev-support", "fact-support"),
                evidence("ev-adverse", "fact-adverse"),
                evidence("ev-weak", "fact-weak")));

        com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot organize =
                new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot();
        organize.setLedgerFactRevision("3");
        organize.setPropositions(List.of(strong, weak));
        organize.setElements(List.of(element));
        organize.setFacts(List.of("RAW_ORGANIZE_FULL_TEXT"));

        return CaseAnalysisSessionDocument.builder()
                .sessionId("session-1")
                .issueRevision(7L)
                .factRevision(3L)
                .organize(organize)
                .analysisIssues(List.of(issue))
                .issueConclusions(List.of(conclusion))
                .evidenceSnapshot(snapshot)
                .build();
    }

    private static AnalysisProposition proposition(
            String id,
            BurdenParty burden,
            ProofStrength strength,
            List<String> evidence,
            List<String> adverse) {
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId(id);
        proposition.setText(id);
        proposition.setBurdenParty(burden);
        proposition.setCurrentProofStrength(strength);
        proposition.setEvidenceIds(evidence);
        proposition.setAdverseFactIds(adverse);
        proposition.setSessionId("session-1");
        proposition.setRevision("3");
        proposition.setSourceRefs(List.of(source(id, "证据原文不得进入结果上下文")));
        return proposition;
    }

    private static EvidenceRef evidence(String evidenceId, String factId) {
        EvidenceRef ref = new EvidenceRef();
        ref.setEvidenceId(evidenceId);
        ref.setFactId(factId);
        ref.setLocator("合同.pdf:p.1");
        ref.setDisplayName("证据-" + evidenceId);
        ref.setStatus("VERIFIED");
        ref.setUsableFor(List.of("P06", "P07", "P08", "P09", "P10"));
        return ref;
    }

    public static SourceRef source(String id, String quote) {
        return new SourceRef(
                "attachment-1", "合同.pdf", 1, 1, id, quote, "0.9",
                SourceRefType.MATERIAL_SEGMENT, id);
    }
}
