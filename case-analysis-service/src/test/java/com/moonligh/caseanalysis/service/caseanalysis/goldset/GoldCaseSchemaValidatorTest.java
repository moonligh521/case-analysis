package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class GoldCaseSchemaValidatorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final GoldCaseSchemaValidator validator = new GoldCaseSchemaValidator(mapper);

    @Test
    void validatesCompleteSchemaAndSemanticReferences() throws Exception {
        assertDoesNotThrow(() -> validator.validate(validCase()));
    }

    @Test
    void rejectsGoldSuppliedActualFields() throws Exception {
        ObjectNode root = (ObjectNode) validCase();
        root.set("observed", mapper.createObjectNode());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(root));

        root.remove("observed");
        ((ObjectNode) root.at("/executionFixture")).set("observedFields", mapper.createArrayNode());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(root));
    }

    @Test
    void enforcesSchemaConstEnumPatternAndAdditionalProperties() throws Exception {
        ObjectNode wrongVersion = (ObjectNode) validCase();
        wrongVersion.put("schemaVersion", "2.0");
        assertThrows(IllegalArgumentException.class, () -> validator.validate(wrongVersion));

        ObjectNode wrongDomain = (ObjectNode) validCase();
        wrongDomain.put("domain", "CRIMINAL");
        assertThrows(IllegalArgumentException.class, () -> validator.validate(wrongDomain));

        ObjectNode unknown = (ObjectNode) validCase();
        unknown.put("unexpected", true);
        assertThrows(IllegalArgumentException.class, () -> validator.validate(unknown));
    }

    @Test
    void rejectsMissingAnchorAndDanglingGraphReferences() throws Exception {
        ObjectNode missingAnchor = (ObjectNode) validCase();
        ((ObjectNode) missingAnchor.at("/expected")).withArray("sourceAnchors").removeAll();
        assertThrows(IllegalArgumentException.class, () -> validator.validate(missingAnchor));

        ObjectNode dangling = (ObjectNode) validCase();
        ((ObjectNode) dangling.at("/expected/propositions/0"))
                .withArray("supportingFactIds").removeAll().add("missing");
        assertThrows(IllegalArgumentException.class, () -> validator.validate(dangling));
    }

    @Test
    void rejectsRequiredMetricDimensionWithZeroDenominator() throws Exception {
        ObjectNode root = (ObjectNode) validCase();
        ((ObjectNode) root.get("expected")).withArray("evidenceGaps").removeAll();
        assertThrows(IllegalArgumentException.class, () -> validator.validate(root));
    }

    @Test
    void p11ExpectedDenominatorContainsOnlyRealBlockers() throws Exception {
        ObjectNode warning = (ObjectNode) validCase();
        var blockers = ((ObjectNode) warning.get("expected")).withArray("p11Blockers");
        blockers.remove(0);
        blockers.addObject().put("code", "P11_WARNING_ONLY").put("severity", "WARNING");

        assertThrows(IllegalArgumentException.class, () -> validator.validate(warning));
    }

    @Test
    void rejectsDanglingReferencesAtEveryCanonicalLayer() throws Exception {
        for (String[] target : new String[][] {
                {"/expected/sourceAnchors/0", "materialId", "scalar"},
                {"/expected/propositions/0", "supportingFactIds", "array"},
                {"/expected/elements/0", "supportingFactIds", "array"},
                {"/expected/elements/0", "propositionIds", "array"},
                {"/expected/issues/0", "elementIds", "array"},
                {"/expected/researchQuestions/0", "issueIds", "array"},
                {"/expected/authorities/0", "rqIds", "array"},
                {"/expected/issueConclusions/0", "issueId", "scalar"},
                {"/expected/issueConclusions/0", "supportingElementIds", "array"},
                {"/expected/issueConclusions/0", "authorityRefs", "array"},
                {"/expected/issueConclusions/0", "evidenceGapIds", "array"},
                {"/expected/evidenceGaps/0", "propositionId", "scalar"},
                {"/expected/evidenceGaps/0", "elementIds", "array"}
        }) {
            ObjectNode root = (ObjectNode) validCase();
            ObjectNode row = (ObjectNode) root.at(target[0]);
            if ("array".equals(target[2])) row.withArray(target[1]).removeAll().add("missing-id");
            else row.put(target[1], "missing-id");
            assertThrows(IllegalArgumentException.class, () -> validator.validate(root),
                    target[0] + "/" + target[1]);
        }
    }

    @Test
    void rejectsGoldOnlyFactLabelsInRawInput() throws Exception {
        ObjectNode labeled = (ObjectNode) validCase();
        labeled.withObject("/input").putArray("facts").addObject()
                .put("id", "GOLD-LABEL")
                .put("status", "PROVEN");
        assertThrows(IllegalArgumentException.class, () -> validator.validate(labeled));
    }

    static JsonNode validCase() throws Exception {
        try (var input = GoldCaseSchemaValidatorTest.class.getClassLoader()
                .getResourceAsStream("goldset/contract-dispute-2/case.json")) {
            return new ObjectMapper().readTree(input);
        }
    }
}
