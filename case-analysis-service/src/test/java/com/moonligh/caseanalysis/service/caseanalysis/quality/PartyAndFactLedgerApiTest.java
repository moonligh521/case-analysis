package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionRejectReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PartyAndFactLedgerApiTest {

    @Test
    void confirmPartyRequiresSnapshotEvidenceAndMarksStale() {
        CaseAnalysisSessionDocument doc = baseDoc();
        PartyResolutionConfirmReq req = new PartyResolutionConfirmReq();
        req.setSessionId("s1");
        req.setPartyId("plaintiff-1");
        req.setRelation("CONTRACT_PARTY");
        req.setStatus("PROVEN");
        req.setEvidenceIds(List.of("ev-1"));
        req.setNote("印章一致");

        PartyResolution party = new PartyResolutionService().confirm(doc, req);
        assertEquals("PROVEN", party.getStatus());
        assertEquals("CONTRACT_PARTY", party.getRelation());
        assertEquals(2L, doc.getOrganizeRev());
        assertEquals(1L, doc.getFactRevision());
        assertEquals("snap-1", doc.getEvidenceSnapshot().getSnapshotId());
    }

    @Test
    void partyConfirmationAdvancesFactRevisionThenDeterministicRefreshMakesProjectionReady() {
        CaseAnalysisSessionDocument doc =
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        PartyResolution party = new PartyResolution();
        party.setPartyId("plaintiff-1");
        party.setStatus("PENDING_VERIFY");
        doc.setPartyResolutions(new ArrayList<>(List.of(party)));
        doc.getOrganize().getPropositions().get(0).setSourceRefs(List.of(
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest
                        .source("ev-support", "raw"),
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest
                        .source("ev-adverse", "raw")));
        doc.getOrganize().getPropositions().get(1).setSourceRefs(List.of(
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest
                        .source("ev-weak", "raw")));
        PartyResolutionConfirmReq req = new PartyResolutionConfirmReq();
        req.setPartyId("plaintiff-1");
        req.setStatus("PROVEN");
        req.setEvidenceIds(List.of("ev-support"));

        new PartyResolutionService().confirm(doc, req);

        assertEquals(4L, doc.getFactRevision());
        assertEquals("3", doc.getEvidenceSnapshot().getSourceRevision());
        assertEquals(
                com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                        .Readiness.STALE_RESULT,
                com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                        .readiness(doc));

        new EvidenceSnapshotProjector().refresh(doc, List.of(), List.of());

        assertEquals("4", doc.getEvidenceSnapshot().getSourceRevision());
        assertTrue(doc.getEvidenceSnapshot().getHash() != null
                && !doc.getEvidenceSnapshot().getHash().isBlank());
        assertDoesNotThrow(() ->
                com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext.from(doc));
    }

    @Test
    void confirmRejectsForeignEvidenceId() {
        CaseAnalysisSessionDocument doc = baseDoc();
        PartyResolutionConfirmReq req = new PartyResolutionConfirmReq();
        req.setSessionId("s1");
        req.setPartyId("plaintiff-1");
        req.setStatus("PROVEN");
        req.setEvidenceIds(List.of("foreign"));
        assertThrows(IllegalArgumentException.class, () -> new PartyResolutionService().confirm(doc, req));
    }

    @Test
    void rejectPartySetsRejected() {
        CaseAnalysisSessionDocument doc = baseDoc();
        PartyResolutionRejectReq req = new PartyResolutionRejectReq();
        req.setSessionId("s1");
        req.setPartyId("plaintiff-1");
        req.setNote("非合同主体");
        assertEquals("REJECTED", new PartyResolutionService().reject(doc, req).getStatus());
    }

    @Test
    void acceptedFactNeedsVerifiedEvidence() {
        CaseAnalysisSessionDocument doc = baseDoc();
        FactItem fact = new FactItem();
        fact.setFactId("f1");
        fact.setStatus("UNRESOLVED");
        fact.setConflictsWith(new ArrayList<>(List.of("f2")));
        doc.setFactLedger(new ArrayList<>(List.of(fact)));

        FactLedgerResolveConflictReq bad = new FactLedgerResolveConflictReq();
        bad.setSessionId("s1");
        bad.setFactId("f1");
        bad.setResolution("ACCEPTED");
        assertThrows(IllegalArgumentException.class, () -> new FactLedgerConflictService().resolve(doc, bad));

        FactLedgerResolveConflictReq ok = new FactLedgerResolveConflictReq();
        ok.setSessionId("s1");
        ok.setFactId("f1");
        ok.setResolution("ACCEPTED");
        ok.setEvidenceIds(List.of("ev-1"));
        assertEquals("VERIFIED", new FactLedgerConflictService().resolve(doc, ok).getStatus());
    }

    private static CaseAnalysisSessionDocument baseDoc() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        doc.setOrganizeRev(1L);
        doc.setResults(new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults());
        PartyResolution party = new PartyResolution();
        party.setPartyId("plaintiff-1");
        party.setCanonicalName("甲公司");
        party.setStatus("PENDING_VERIFY");
        doc.setPartyResolutions(new ArrayList<>(List.of(party)));
        EvidenceSnapshot snapshot = new EvidenceSnapshot();
        snapshot.setSnapshotId("snap-1");
        EvidenceRef ref = new EvidenceRef();
        ref.setEvidenceId("ev-1");
        ref.setStatus("VERIFIED");
        snapshot.setEvidence(new ArrayList<>(List.of(ref)));
        doc.setEvidenceSnapshot(snapshot);
        return doc;
    }
}
