package com.moonligh.caseanalysis.controller.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.req.RevisionedActionReq;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisMutationContractTest {
    @Test
    void everySessionMutationUsesStrongRevisionedActionDto() {
        assertRevisioned(CaseAnalysisCasesController.class, Map.ofEntries(
                Map.entry("nextStep", 0),
                Map.entry("saveDraft", 0),
                Map.entry("delete", 0),
                Map.entry("removeAttachment", 0),
                Map.entry("disputeItemRegen", 0),
                Map.entry("specialResearchStart", 0),
                Map.entry("resultsRegen", 0),
                Map.entry("resultsReAudit", 0),
                Map.entry("export", 0),
                Map.entry("confirmPartyResolution", 0),
                Map.entry("rejectPartyResolution", 0),
                Map.entry("resolvePartyIdentity", 0),
                Map.entry("resolveFactConflict", 0)));
        assertRevisioned(OcrReviewController.class, Map.of(
                "decide", 0,
                "saveRevision", 0,
                "confirmRevision", 0));
        assertRevisioned(CaseAnalysisController.class, Map.of(
                "cancelOcr", 0,
                "resumeOcr", 0));
        assertRevisioned(CaseAnalysisEvalController.class, Map.of("humanReview", 0));
    }

    private static void assertRevisioned(Class<?> controller, Map<String, Integer> mutationMethods) {
        for (Map.Entry<String, Integer> entry : mutationMethods.entrySet()) {
            Method method = java.util.Arrays.stream(controller.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(entry.getKey()))
                    .findFirst()
                    .orElseThrow();
            Class<?> requestType = method.getParameterTypes()[entry.getValue()];
            assertTrue(
                    RevisionedActionReq.class.isAssignableFrom(requestType),
                    () -> controller.getSimpleName() + "." + method.getName()
                            + " must use RevisionedActionReq, got " + requestType.getName());
        }
    }
}
