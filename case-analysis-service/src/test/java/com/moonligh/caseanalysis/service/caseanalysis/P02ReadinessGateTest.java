package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import com.moonligh.caseanalysis.material.MaterialPageView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class P02ReadinessGateTest {

    @Test
    void confirmedReadableArtifactNeedsPageFactsBeforeP03() {
        StandaloneInputPack noFacts = pack(List.of());

        LegalAiException error =
                assertThrows(LegalAiException.class, () ->
                        new P02ReadinessGate(new StandaloneInputPackValidator()).validate(noFacts));

        assertEquals("P02_NOT_READY", error.getErrorCode());
    }

    @Test
    void allowsP03WhenConfirmedTextAndPageFactsAreFrozen() {
        var fact = new CaseMaterialFactSet.CaseMaterialFact(
                "f1", "EVENT", "delivery", Map.of("status", "delivered"), List.of());

        assertDoesNotThrow(() ->
                new P02ReadinessGate(new StandaloneInputPackValidator()).validate(pack(List.of(fact))));
    }

    private static StandaloneInputPack pack(List<CaseMaterialFactSet.CaseMaterialFact> facts) {
        MaterialArtifactEntry artifact = MaterialArtifactEntry.included(
                "a1", "ocr:1", "confirm:1", true, "甲公司已经交付设备。",
                List.of(new MaterialPageQualityView(1, "SUCCESS", "甲公司已经交付设备。", 0.95, false)));
        return new StandaloneInputPack(
                "sid", "2", Instant.now(), "甲公司请求支付货款", "付款责任", "", "",
                facts.isEmpty() ? "PENDING" : "CASE_READY",
                List.of(artifact), facts, List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
