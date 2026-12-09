package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseAnalysisOrchestratorQualityModeTest {

    @Test
    void unifiedStandaloneInputUsesItsValidatedP02GateInsteadOfLegacyP01NodeRecord() {
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "1", Instant.now(), "案情", "重点", "原告代理人", "追偿", "READY",
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .standaloneInputPack(pack)
                .build();

        assertFalse(CaseAnalysisOrchestratorImpl.requiresLegacyInputQuality(doc));
        assertTrue(CaseAnalysisOrchestratorImpl.requiresLegacyInputQuality(new CaseAnalysisSessionDocument()));
    }
}
