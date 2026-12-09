package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimCertainty;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ContractValidation;
import com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageReport;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportEdge;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportRelation;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11TestFixtures;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class P11SafetyGateTest {

    @Test
    void safetyGateOnlyWhenBothFlagsOn() {
        P11SafetyProperties props = new P11SafetyProperties();
        props.setSafetyGateEnabled(true);
        props.setBlockModelAuditOnCriticalPath(true);
        P11SafetyGate gate = new P11SafetyGate(
                props,
                new InMemoryCaseAnalysisQualityReportRepository(),
                new P11UpstreamRepairPolicy(new QualityIssueClassifier()),
                new PublishEligibilityPolicy());
        assertTrue(gate.useSafetyGateOnly());
        assertEquals(Boolean.TRUE, gate.seed().getPassed());
    }

    @Test
    void deterministicAuditDoesNotRewriteUnprovenPaymentLanguage() {
        P11SafetyGate gate = new P11SafetyGate(
                new P11SafetyProperties(),
                new InMemoryCaseAnalysisQualityReportRepository(),
                new P11UpstreamRepairPolicy(new QualityIssueClassifier()),
                new PublishEligibilityPolicy());
        var doc = P11TestFixtures.clean("CONTRACT");
        var phase = new com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditionStatus("UNPROVEN");
        doc.getOrganize().setPaymentPhases(java.util.List.of(phase));
        String original = "付款条件已成就，应当支付";
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", original);

        gate.applyDeterministicAudit(doc, gate.seed());

        assertEquals(original, doc.getResults().getOpinion().getSections().get(0).get("conclusion"));
    }

    @Test
    void deterministicAuditBlocksEvenWhenModelGuardPassed() {
        P11SafetyGate gate = new P11SafetyGate(
                new P11SafetyProperties(),
                new InMemoryCaseAnalysisQualityReportRepository(),
                new P11UpstreamRepairPolicy(new QualityIssueClassifier()),
                new PublishEligibilityPolicy());
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("opinion").setStatus("FAILED");
        CaseGuardResult model = gate.seed();
        model.setPassed(true);

        CaseGuardResult result = gate.applyDeterministicAudit(doc, model);

        assertFalse(Boolean.TRUE.equals(result.getPassed()));
        assertTrue(result.getIssueItems().stream().anyMatch(i -> "P11_TAB_NOT_SUCCESS".equals(i.getCode())));
    }

    @Test
    void existingPassSampleStillPassesWhenEnforceOnWithoutContracts() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.setClaimSupportContracts(null);
        doc.setFactCoverageReport(null);
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(Boolean.TRUE.equals(result.getPassed()));
    }

    @Test
    void enforceBlocksMissingEvidence() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.setClaimSupportContracts(List.of(contract(ClaimCertainty.DETERMINATE, List.of("f1"), List.of(), List.of())));
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(hasCode(result, "FACT_EVIDENCE_MISSING"));
        assertFalse(Boolean.TRUE.equals(result.getPassed()));
    }

    @Test
    void enforceBlocksUnresolvedFactConflict() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.setFactCoverageReport(new FactCoverageReport(
                "r1",
                "1",
                "snap",
                List.of(new FactCoverageItem("f1", "e1", EvidenceState.CONFLICTED, List.of(), "g1", "")),
                ""));
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(hasCode(result, "FACT_CONFLICT_UNRESOLVED"));
    }

    @Test
    void enforceBlocksAuthorityNotSupportingClaim() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "hash-1", 1, "b1", 0, 8);
        doc.setFactCoverageReport(coverage("f1", anchor));
        doc.setClaimSupportContracts(List.of(contract(
                ClaimCertainty.DETERMINATE,
                List.of("f1"),
                List.of(new SupportEdge("auth-1", SupportRelation.PARTIALLY_SUPPORTS, "")),
                List.of())));
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(hasCode(result, "AUTHORITY_NOT_SUPPORTING_CLAIM"));
    }

    @Test
    void enforceBlocksUnaddressedCounterAuthority() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "hash-1", 1, "b1", 0, 8);
        doc.setFactCoverageReport(coverage("f1", anchor));
        AuthorityRef ref = new AuthorityRef();
        ref.setRetrievalHitId("auth-1");
        ref.setEffectiveFrom(LocalDate.of(2020, 1, 1));
        ref.setEffectiveTo(LocalDate.of(2026, 1, 1));
        doc.setAuthorityRefs(List.of(ref));
        doc.setClaimSupportContracts(List.of(contract(
                ClaimCertainty.DETERMINATE,
                List.of("f1"),
                List.of(new SupportEdge("auth-1", SupportRelation.SUPPORTS, "")),
                List.of(new SupportEdge("auth-2", SupportRelation.CONTRADICTS, "未回应")))));
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(hasCode(result, "COUNTER_AUTHORITY_UNADDRESSED"));
    }

    @Test
    void enforceBlocksUnknownAuthorityTime() {
        P11SafetyGate gate = gate(enforceOn());
        var doc = P11TestFixtures.clean("CONTRACT");
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "hash-1", 1, "b1", 0, 8);
        doc.setFactCoverageReport(coverage("f1", anchor));
        doc.setClaimSupportContracts(List.of(contract(
                ClaimCertainty.DETERMINATE,
                List.of("f1"),
                List.of(new SupportEdge("auth-1", SupportRelation.SUPPORTS, "")),
                List.of())));
        CaseGuardResult result = gate.applySupportContracts(doc, gate.seed());
        assertTrue(hasCode(result, "AUTHORITY_TIME_UNRESOLVED"));
    }

    private static P11SafetyGate gate(P11SafetyProperties props) {
        return new P11SafetyGate(
                props,
                new InMemoryCaseAnalysisQualityReportRepository(),
                new P11UpstreamRepairPolicy(new QualityIssueClassifier()),
                new PublishEligibilityPolicy());
    }

    private static P11SafetyProperties enforceOn() {
        P11SafetyProperties props = new P11SafetyProperties();
        props.setClaimContractEnforce(true);
        return props;
    }

    private static boolean hasCode(CaseGuardResult result, String code) {
        return result.getIssueItems().stream().anyMatch(item -> code.equals(item.getCode()));
    }

    private static FactCoverageReport coverage(String factId, EvidenceAnchor anchor) {
        return new FactCoverageReport(
                "r1",
                "1",
                "snap",
                List.of(new FactCoverageItem(factId, "e1", EvidenceState.CONFIRMED, List.of(anchor), "", "")),
                "");
    }

    private static ClaimSupportContract contract(
            ClaimCertainty certainty,
            List<String> factIds,
            List<SupportEdge> authorities,
            List<SupportEdge> counters) {
        return new ClaimSupportContract(
                "c1",
                MatterRef.of("tenant-a", "matter-1"),
                "session-1",
                "1",
                "snap",
                "claim-1",
                "应支付货款",
                certainty,
                List.of("p1"),
                factIds,
                authorities,
                counters,
                List.of(),
                Instant.parse("2024-06-01T00:00:00Z"),
                ContractValidation.PASS,
                "bundle-1",
                "");
    }
}
