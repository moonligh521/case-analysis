package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.service.caseanalysis.projection.ExtensionQuestionProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.JudgmentConclusionProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.LawApplicationProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.OpinionConclusionProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.P09EvidenceMatrixProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ProjectionAssertionFieldContract;
import java.lang.reflect.Array;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProjectionAssertionFieldContractTest {
    @Test
    void centralContractUsesDeclarationsFromAllFiveProjectors() {
        assertEquals(JudgmentConclusionProjector.ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.assertionFields("judgment"));
        assertEquals(LawApplicationProjector.ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.assertionFields("lawApply"));
        assertEquals(OpinionConclusionProjector.ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.assertionFields("opinion"));
        assertEquals(P09EvidenceMatrixProjector.ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.assertionFields("evidence"));
        assertEquals(ExtensionQuestionProjector.ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.assertionFields("extend"));
        assertEquals(OpinionConclusionProjector.QUOTED_FIELDS,
                ProjectionAssertionFieldContract.quotedFields("opinion"));
        assertEquals(LawApplicationProjector.QUOTED_FIELDS,
                ProjectionAssertionFieldContract.quotedFields("lawApply"));
        assertEquals(JudgmentConclusionProjector.NON_ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.nonAssertionFields("judgment"));
        assertEquals(P09EvidenceMatrixProjector.NON_ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.nonAssertionFields("evidence"));
        assertEquals(ExtensionQuestionProjector.NON_ASSERTION_FIELDS,
                ProjectionAssertionFieldContract.nonAssertionFields("extend"));
    }

    @Test
    void everyTextFieldInRealProjectionRowsHasExplicitRole() {
        var doc = P11TestFixtures.clean("TORT");
        Set<String> seenBlocks = new LinkedHashSet<>();
        for (var block : P11ValidationSupport.resultBlocks(doc.getResults())) {
            for (Map<String, Object> row : block.statements()) {
                seenBlocks.add(block.name());
                row.forEach((field, value) -> {
                    if (containsText(value)) {
                        assertNotEquals(
                                ProjectionAssertionFieldContract.FieldRole.UNKNOWN,
                                ProjectionAssertionFieldContract.role(block.name(), field),
                                block.name() + "." + field);
                    }
                });
            }
        }
        assertEquals(Set.of("judgment", "lawApply", "opinion", "evidence", "extend"), seenBlocks);
    }

    @Test
    void futureUnknownTextFieldFailsClosedAndQuotedFieldsStayExcluded() {
        assertEquals(
                ProjectionAssertionFieldContract.FieldRole.UNKNOWN,
                ProjectionAssertionFieldContract.role("opinion", "futureNarrative"));
        assertEquals(
                ProjectionAssertionFieldContract.FieldRole.QUOTED,
                ProjectionAssertionFieldContract.role("opinion", "partyArguments"));
        assertTrue(StructuredTextWalker.assertionText("opinion", Map.of(
                "conclusion", "责任待核验",
                "partyArguments", "责任比例80%")).contains("责任待核验"));
        assertTrue(!StructuredTextWalker.assertionText("opinion", Map.of(
                "partyArguments", "责任比例80%")).contains("80%"));
    }

    private static boolean containsText(Object value) {
        if (value instanceof CharSequence) return true;
        if (value instanceof Map<?, ?> map) return map.values().stream().anyMatch(
                ProjectionAssertionFieldContractTest::containsText);
        if (value instanceof Collection<?> values) return values.stream().anyMatch(
                ProjectionAssertionFieldContractTest::containsText);
        if (value != null && value.getClass().isArray()) {
            for (int i = 0; i < Array.getLength(value); i++) {
                if (containsText(Array.get(value, i))) return true;
            }
        }
        return false;
    }
}
