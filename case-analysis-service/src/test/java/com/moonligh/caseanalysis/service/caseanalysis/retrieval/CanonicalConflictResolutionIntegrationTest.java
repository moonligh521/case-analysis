package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.CanonicalLedgerAssembler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementValidator;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.PropositionLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseFactBridge;
import com.moonligh.caseanalysis.service.caseanalysis.quality.FactLedgerConflictService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CanonicalConflictResolutionIntegrationTest {

    private final CanonicalLedgerAssembler assembler = new CanonicalLedgerAssembler(
            DomainRulePackRegistry.loadDefaults(),
            new PropositionLedgerCompiler(),
            new ElementLedgerCompiler(),
            new ElementValidator());

    @Test
    void acceptedLawyerResolutionOverridesFrozenConflictWithoutDuplicateAndFeedsP04() {
        StandaloneInputPack pack = pack(
                List.of(material("mf-delivery", "raw-delivery", "卖方已经交付设备", "PERFORMANCE")),
                List.of(conflict("mf-delivery")));
        FactItem ledgerFact = resolution(
                "ledger-delivery", "raw-delivery", "卖方已经交付设备", null, "UNRESOLVED");
        ledgerFact.setEvidenceIds(List.of());
        EvidenceRef verified = new EvidenceRef();
        verified.setEvidenceId("raw-delivery");
        verified.setStatus("VERIFIED");
        EvidenceSnapshot evidenceSnapshot = new EvidenceSnapshot();
        evidenceSnapshot.setEvidence(List.of(verified));
        CaseAnalysisSessionDocument actionDoc = new CaseAnalysisSessionDocument();
        actionDoc.setFactLedger(List.of(ledgerFact));
        actionDoc.setEvidenceSnapshot(evidenceSnapshot);
        actionDoc.setOrganize(contractSnapshot());
        FactLedgerResolveConflictReq request = new FactLedgerResolveConflictReq();
        request.setFactId("ledger-delivery");
        request.setResolution("ACCEPTED");
        request.setEvidenceIds(List.of("raw-delivery"));
        new FactLedgerConflictService().resolve(actionDoc, request);

        CaseOrganizeSnapshot snapshot = contractSnapshot();
        CaseFactBridge.mergeLawyerConfirmedFacts(
                actionDoc.getFactLedger(), actionDoc.getEvidenceSnapshot(), snapshot);

        assembler.compileInto(pack, "11", snapshot);

        List<CaseFact> deliveryFacts = snapshot.getCaseFacts().stream()
                .filter(f -> f.getProposition().contains("已经交付")).toList();
        assertEquals(1, deliveryFacts.size());
        assertEquals(InformationState.LAWYER_CONFIRMED, deliveryFacts.get(0).getInformationState());
        var performance = snapshot.getElements().stream()
                .filter(e -> "PERFORMANCE".equals(e.getElementCode())).findFirst().orElseThrow();
        assertEquals(SupportStatus.SUPPORTED, performance.getSupportStatus());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(snapshot);
        assertEquals(
                List.of(deliveryFacts.get(0).getCaseFactId()),
                RuleBasedQueryPlanFactory.confirmedFactRefs(doc));
    }

    @Test
    void rejectedLawyerResolutionIsAdverseAndNeverSupporting() {
        StandaloneInputPack pack = pack(
                List.of(material("mf-delivery", "raw-delivery", "卖方已经交付设备", "PERFORMANCE")),
                List.of(conflict("mf-delivery")));
        CaseOrganizeSnapshot snapshot = contractSnapshot();
        CaseFactBridge.mergeLawyerConfirmedFacts(
                List.of(resolution(
                        "ledger-delivery", null, "[材料:材料.pdf · p.1] 卖方已经交付设备",
                        "REJECTED", "REJECTED")),
                snapshot);

        assembler.compileInto(pack, "12", snapshot);

        CaseFact fact = snapshot.getCaseFacts().stream()
                .filter(f -> f.getProposition().contains("已经交付")).findFirst().orElseThrow();
        assertEquals("REJECTED", fact.getStatus());
        var performance = snapshot.getElements().stream()
                .filter(e -> "PERFORMANCE".equals(e.getElementCode())).findFirst().orElseThrow();
        assertTrue(performance.getSupportingFactIds().isEmpty());
        assertEquals(List.of(fact.getCaseFactId()), performance.getAdverseFactIds());
        assertFalse(performance.getSupportStatus() == SupportStatus.SUPPORTED);
    }

    @Test
    void partialResolutionLeavesUnresolvedOpposingMaterialContested() {
        StandaloneInputPack pack = pack(
                List.of(
                        material("mf-delivery", "raw-delivery", "卖方已经交付设备", "PERFORMANCE"),
                        material("mf-opposing", "raw-opposing", "买方称设备尚未验收", "ACCEPTANCE")),
                List.of(conflict("mf-delivery", "mf-opposing")));
        CaseOrganizeSnapshot snapshot = contractSnapshot();
        CaseFactBridge.mergeLawyerConfirmedFacts(
                List.of(resolution("ledger-delivery", "raw-delivery", "卖方已经交付设备", "ACCEPTED", "VERIFIED")),
                snapshot);

        assembler.compileInto(pack, "13", snapshot);

        assertEquals(2, snapshot.getCaseFacts().size());
        assertEquals(
                InformationState.LAWYER_CONFIRMED,
                snapshot.getCaseFacts().stream()
                        .filter(f -> f.getProposition().contains("已经交付")).findFirst().orElseThrow()
                        .getInformationState());
        assertEquals(
                InformationState.CONTESTED,
                snapshot.getCaseFacts().stream()
                        .filter(f -> f.getProposition().contains("尚未验收")).findFirst().orElseThrow()
                        .getInformationState());
    }

    @Test
    void sharedAttachmentAloneCannotAssociateResolutionToWrongMaterialFact() {
        StandaloneInputPack pack = pack(
                List.of(
                        material("mf-delivery", "raw-delivery", "卖方已经交付设备", "PERFORMANCE"),
                        material("mf-payment", "raw-payment", "买方已经支付货款", "PAYMENT")),
                List.of(conflict("mf-delivery", "mf-payment")));
        FactItem item = resolution(
                "ledger-other", "decision-evidence", "其他事项已由律师确认", "ACCEPTED", "VERIFIED");
        item.setNormalizedKey("other");
        EvidenceRef evidence = new EvidenceRef();
        evidence.setEvidenceId("decision-evidence");
        evidence.setAttachmentId("a1");
        EvidenceSnapshot evidenceSnapshot = new EvidenceSnapshot();
        evidenceSnapshot.setEvidence(List.of(evidence));
        CaseOrganizeSnapshot snapshot = contractSnapshot();
        CaseFactBridge.mergeLawyerConfirmedFacts(List.of(item), evidenceSnapshot, snapshot);

        assembler.compileInto(pack, "14", snapshot);

        assertTrue(snapshot.getCaseFacts().stream()
                .filter(f -> f.getSourceMaterialFactIds().contains("mf-delivery")
                        || f.getSourceMaterialFactIds().contains("mf-payment"))
                .allMatch(f -> f.getInformationState() == InformationState.CONTESTED));
    }

    private static FactItem resolution(
            String id, String evidenceId, String statement, String resolution, String status) {
        FactItem item = new FactItem();
        item.setFactId(id);
        item.setNormalizedKey("delivery");
        item.setStatement(statement);
        item.setResolution(resolution);
        item.setStatus(status);
        item.setEvidenceIds(evidenceId == null ? List.of() : List.of(evidenceId));
        return item;
    }

    private static CaseMaterialFactSet.CaseMaterialFact material(
            String id, String evidenceId, String quote, String type) {
        return new CaseMaterialFactSet.CaseMaterialFact(
                id, type, "delivery", Map.of("description", quote),
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "a1", "材料.pdf", 1, 1, evidenceId, quote, "0.96")));
    }

    private static CaseMaterialFactSet.CaseMaterialConflict conflict(String... factIds) {
        return new CaseMaterialFactSet.CaseMaterialConflict(
                "EVENT", "delivery", List.of(factIds), "记载冲突");
    }

    private static StandaloneInputPack pack(
            List<CaseMaterialFactSet.CaseMaterialFact> facts,
            List<CaseMaterialFactSet.CaseMaterialConflict> conflicts) {
        return new StandaloneInputPack(
                "sid", "input-1", Instant.parse("2026-09-09T00:00:00Z"), "", "", "", "",
                "CASE_READY", List.of(), facts, conflicts, List.of(), List.of(), List.of(), List.of());
    }

    private static CaseOrganizeSnapshot contractSnapshot() {
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setScenarioType("CONTRACT");
        snapshot.setScenarioTypes(List.of("CONTRACT"));
        return snapshot;
    }
}
