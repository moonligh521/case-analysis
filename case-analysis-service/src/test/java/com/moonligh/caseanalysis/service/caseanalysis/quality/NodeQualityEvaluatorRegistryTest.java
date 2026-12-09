package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NodeQualityEvaluatorRegistryTest {

    @Test
    void allP01ToP11Present() {
        NodeQualityEvaluatorRegistry registry = new NodeQualityEvaluatorRegistry(List.of(
                new OcrArtifactQualityEvaluator(),
                new FactSourceCoverageQualityEvaluator(),
                new P03QualityEvaluator(),
                new P04QualityEvaluator(),
                new P05QualityEvaluator(),
                new P06QualityEvaluator(),
                new P07QualityEvaluator(),
                new P08QualityEvaluator(),
                new P09QualityEvaluator(),
                new P10QualityEvaluator(),
                new P11QualityEvaluator()));
        for (String code : List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11")) {
            assertTrue(registry.has(code));
            assertNotNull(registry.require(code));
        }
    }

    @Test
    void missingEvaluatorFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () -> new NodeQualityEvaluatorRegistry(List.of(new P03QualityEvaluator())));
    }
}
