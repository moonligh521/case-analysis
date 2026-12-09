package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import java.util.List;
import org.junit.jupiter.api.Test;

class StructuralValidatorTest {
    private final StructuralValidator validator = new StructuralValidator();

    @Test
    void cleanCurrentProjectionPasses() {
        assertTrue(validator.validate(P11ValidationContext.from(P11TestFixtures.clean("CONTRACT"))).isEmpty());
    }

    @Test
    void failedTabAndUnresolvedMatrixRowAreBlockers() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("opinion").setStatus("FAILED");
        EvidenceMatrixRow dangling = doc.getEvidenceMatrix().get(0);
        dangling.setPropositionId("missing-proposition");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertEquals(P11IssueSeverity.BLOCKER, issue(issues, "P11_TAB_NOT_SUCCESS").severity());
        assertEquals(List.of("opinion"), issue(issues, "P11_TAB_NOT_SUCCESS").relatedIds());
        assertEquals("STEP4/P08", issue(issues, "P11_TAB_NOT_SUCCESS").repairStep());
        assertEquals(P11IssueSeverity.BLOCKER, issue(issues, "P11_MATRIX_ROW_UNRESOLVED").severity());
    }

    @Test
    void staleProjectionAndDanglingCanonicalIdAreBlockers() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.setResultProjectionRevision("6");
        var ids = new java.util.ArrayList<>(doc.getResults().getLawApply().getCanonicalIds());
        ids.add("invented-id");
        doc.getResults().getLawApply().setCanonicalIds(ids);

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertEquals(List.of("6", "7"), issue(issues, "P11_STALE_RESULT").relatedIds());
        assertEquals(List.of("invented-id"), issue(issues, "P11_DANGLING_CANONICAL_REF").relatedIds());
    }

    @Test
    void productionSuccessOutcomesPassAndFallbackWarns() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("judgment").setOutcome("MODEL_RETRY_OK");
        doc.getResultsMeta().get("lawApply").setOutcome("RULE_BASED_OK");
        doc.getResultsMeta().get("extend").setOutcome("FALLBACK_OK");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER));
        assertEquals(P11IssueSeverity.WARNING, issue(issues, "P11_TAB_FALLBACK").severity());
    }

    @Test
    void allowedNoDataNeedsReasonAndIsWarning() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("lawApply").setStatus("NO_DATA");
        doc.getResultsMeta().get("lawApply").setOutcome(null);
        doc.getResultsMeta().get("lawApply").setNoDataReason("无已核验法源");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER));
        assertEquals(P11IssueSeverity.WARNING, issue(issues, "P11_TAB_NO_DATA").severity());
    }

    private static P11QualityIssue issue(List<P11QualityIssue> issues, String code) {
        return issues.stream().filter(i -> code.equals(i.code())).findFirst().orElseThrow();
    }
}
