package com.moonligh.caseanalysis.infra.caeval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LawyerEvalDimensionCatalogTest {

    @Test
    void checkpointWeightsSumTo100() {
        for (int cp : List.of(1, 2, 3, 4, 5)) {
            List<Map<String, Object>> dims = LawyerEvalDimensionCatalog.dimensionsForCheckpoint(cp);
            int sum = dims.stream().mapToInt(d -> ((Number) d.get("weight")).intValue()).sum();
            assertEquals(100, sum, "checkpoint " + cp);
        }
    }

    @Test
    void resultsHasTwentyOneLawyerItems() {
        assertEquals(21, LawyerEvalDimensionCatalog.dimensionsForCheckpoint(4).size());
        assertEquals(21, LawyerEvalDimensionCatalog.all().size());
    }

    @Test
    void hardFailItemsPresent() {
        long n = LawyerEvalDimensionCatalog.all().stream().filter(LawyerEvalDimensionCatalog.Item::hardFail).count();
        assertTrue(n >= 5);
    }
}
