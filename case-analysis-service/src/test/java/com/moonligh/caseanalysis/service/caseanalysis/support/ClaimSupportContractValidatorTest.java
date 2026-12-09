package com.moonligh.caseanalysis.service.caseanalysis.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimCertainty;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ContractValidation;
import com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportEdge;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportRelation;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimSupportContractValidatorTest {

    private final ClaimSupportContractValidator validator = new ClaimSupportContractValidator();

    @Test
    void determinateWithoutAnchorOrAuthorityIsBlocked() {
        ClaimSupportContract contract = contract(ClaimCertainty.DETERMINATE, List.of("f1"), List.of(), List.of());
        var result = validator.validate(contract, List.of(
                new FactCoverageItem("f1", "e1", EvidenceState.CONFIRMED, List.of(), "", "")));
        assertEquals(ContractValidation.BLOCKED, result.validation());
        assertEquals(ClaimCertainty.INSUFFICIENT_EVIDENCE, result.certainty());
    }

    @Test
    void partialSupportCannotCarryDeterminate() {
        ClaimSupportContract contract = contract(
                ClaimCertainty.DETERMINATE,
                List.of("f1"),
                List.of(new SupportEdge("auth-1", SupportRelation.PARTIALLY_SUPPORTS, "")),
                List.of());
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "h", 1, "b", 0, 1);
        var result = validator.validate(contract, List.of(
                new FactCoverageItem("f1", "e1", EvidenceState.CONFIRMED, List.of(anchor), "", "")));
        assertEquals(ContractValidation.BLOCKED, result.validation());
    }

    @Test
    void unansweredCounterAuthorityBlocks() {
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "h", 1, "b", 0, 1);
        ClaimSupportContract contract = contract(
                ClaimCertainty.DETERMINATE,
                List.of("f1"),
                List.of(new SupportEdge("auth-1", SupportRelation.SUPPORTS, "")),
                List.of(new SupportEdge("auth-2", SupportRelation.CONTRADICTS, "未回应")));
        var result = validator.validate(contract, List.of(
                new FactCoverageItem("f1", "e1", EvidenceState.CONFIRMED, List.of(anchor), "", "")));
        assertEquals(ContractValidation.BLOCKED, result.validation());
    }

    private static ClaimSupportContract contract(
            ClaimCertainty certainty,
            List<String> factIds,
            List<SupportEdge> authorities,
            List<SupportEdge> counters) {
        return new ClaimSupportContract(
                "c1",
                MatterRef.of("tenant-a", "matter-1"),
                "sess-1",
                "r1",
                "snap-1",
                "claim-1",
                "应支付货款",
                certainty,
                List.of("p1"),
                factIds,
                authorities,
                counters,
                List.of(),
                Instant.parse("2024-01-01T00:00:00Z"),
                ContractValidation.PASS,
                "bundle-1",
                "");
    }
}
