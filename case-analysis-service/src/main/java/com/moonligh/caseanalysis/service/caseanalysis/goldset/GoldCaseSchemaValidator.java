package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.InputStream;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Draft-07 structural validation followed by fail-closed canonical graph validation. */
public final class GoldCaseSchemaValidator {
    private static final String SCHEMA_RESOURCE = "goldset/schema/gold-case.schema.json";
    private final ObjectMapper mapper;
    private final JsonSchema schema;

    public GoldCaseSchemaValidator() {
        this(new ObjectMapper());
    }

    public GoldCaseSchemaValidator(ObjectMapper mapper) {
        this.mapper = java.util.Objects.requireNonNull(mapper, "mapper");
        try (InputStream input = GoldCaseSchemaValidator.class.getClassLoader()
                .getResourceAsStream(SCHEMA_RESOURCE)) {
            if (input == null) throw new IllegalStateException("Missing Gold schema: " + SCHEMA_RESOURCE);
            JsonNode schemaNode = mapper.readTree(input);
            schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7).getSchema(schemaNode);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot load Gold schema: " + SCHEMA_RESOURCE, error);
        }
    }

    public void validate(JsonNode root) {
        if (root == null) fail("document is null");
        Set<ValidationMessage> errors = schema.validate(root);
        if (!errors.isEmpty()) {
            String detail = errors.stream().map(ValidationMessage::getMessage).sorted()
                    .collect(Collectors.joining("; "));
            fail("schema: " + detail);
        }
        validateReferences(root);
    }

    public void validate(CaseAnalysisGoldCase goldCase) {
        validate(mapper.valueToTree(goldCase));
    }

    private static void validateReferences(JsonNode root) {
        JsonNode expected = root.get("expected");
        Set<String> anchors = uniqueField(expected.get("sourceAnchors"), "anchorId", "anchor");
        for (JsonNode anchor : expected.get("sourceAnchors")) {
            boolean sourceMatch = false;
            for (JsonNode material : root.at("/input/confirmedOcr")) {
                for (JsonNode page : material.get("pages")) {
                    sourceMatch |= anchor.path("materialId").asText().equals(material.path("materialId").asText())
                            && anchor.path("fileName").asText().equals(material.path("fileName").asText())
                            && anchor.path("pageNo").asInt() == page.path("pageNo").asInt()
                            && page.path("text").asText().contains(anchor.path("quote").asText());
                }
            }
            if (!sourceMatch) fail("anchor has no exact raw confirmed segment: " + anchor.path("anchorId").asText());
        }
        Set<String> facts = uniqueIds(expected.get("facts"), "fact");
        Set<String> propositions = uniqueIds(expected.get("propositions"), "proposition");
        Set<String> elements = uniqueIds(expected.get("elements"), "element");
        Set<String> issues = uniqueIds(expected.get("issues"), "issue");
        Set<String> rqs = uniqueIds(expected.get("researchQuestions"), "research question");
        Set<String> authorities = uniqueIds(expected.get("authorities"), "authority");
        Set<String> conclusions = uniqueIds(expected.get("issueConclusions"), "conclusion");
        Set<String> gaps = uniqueIds(expected.get("evidenceGaps"), "evidence gap");
        Set<String> p02Fields = uniqueIds(expected.get("p02Fields"), "P02 field");

        Set<String> all = new HashSet<>(anchors);
        for (Set<String> category : java.util.List.of(
                p02Fields, facts, propositions, elements, issues, rqs, authorities, conclusions, gaps)) {
            for (String id : category) {
                if (!all.add(id)) fail("canonical ID reused across categories: " + id);
            }
        }
        for (JsonNode fact : expected.get("facts")) {
            if (!root.path("caseId").asText().equals(fact.path("sessionId").asText())) {
                fail("fact sessionId must equal caseId: " + fact.path("id").asText());
            }
            requireRefs(fact, "anchorIds", anchors, "fact anchor");
            if (fact.has("derivedFromFactIds")) {
                requireRefs(fact, "derivedFromFactIds", facts, "derived fact");
            }
        }
        for (JsonNode proposition : expected.get("propositions")) {
            requireRefs(proposition, "supportingFactIds", facts, "proposition supporting fact");
            requireRefs(proposition, "adverseFactIds", facts, "proposition adverse fact");
        }
        for (JsonNode element : expected.get("elements")) {
            requireRefs(element, "supportingFactIds", facts, "element supporting fact");
            requireRefs(element, "adverseFactIds", facts, "element adverse fact");
            requireRefs(element, "contestedFactIds", facts, "element contested fact");
            requireRefs(element, "propositionIds", propositions, "element proposition");
        }
        for (JsonNode issue : expected.get("issues")) {
            requireRefs(issue, "elementIds", elements, "issue element");
            Set<String> expectedCodes = new LinkedHashSet<>();
            for (JsonNode elementId : issue.get("elementIds")) {
                for (JsonNode element : expected.get("elements")) {
                    if (element.path("id").asText().equals(elementId.asText())) {
                        expectedCodes.add(element.path("code").asText());
                    }
                }
            }
            Set<String> declaredCodes = new LinkedHashSet<>();
            issue.get("elementCodes").forEach(value -> declaredCodes.add(value.asText()));
            if (!expectedCodes.equals(declaredCodes)) {
                fail("issue elementCodes do not match elementIds: " + issue.path("id").asText());
            }
        }
        for (JsonNode rq : expected.get("researchQuestions")) {
            requireRefs(rq, "issueIds", issues, "research question issue");
        }
        for (JsonNode authority : expected.get("authorities")) {
            requireRefs(authority, "rqIds", rqs, "authority research question");
            requireRefs(authority, "issueIds", issues, "authority issue");
            Set<String> rqIssues = new HashSet<>();
            for (JsonNode rqId : authority.get("rqIds")) {
                for (JsonNode rq : expected.get("researchQuestions")) {
                    if (rq.path("id").asText().equals(rqId.asText())) {
                        rq.get("issueIds").forEach(value -> rqIssues.add(value.asText()));
                    }
                }
            }
            Set<String> authorityIssues = new HashSet<>();
            authority.get("issueIds").forEach(value -> authorityIssues.add(value.asText()));
            if (!rqIssues.equals(authorityIssues)) {
                fail("authority issueIds must equal its RQ issue topology: "
                        + authority.path("id").asText());
            }
            String retrievalId = retrievalId(authority.path("id").asText());
            boolean fixtureMatch = false;
            for (JsonNode hit : root.at("/executionFixture/authorityHits")) {
                fixtureMatch |= retrievalId.equals(hit.path("retrievalHitId").asText())
                        && authority.path("type").asText().equals(hit.path("authorityType").asText())
                        && authority.path("textAnchor").asText().equals(hit.path("textAnchor").asText());
            }
            if (!fixtureMatch) fail("authority has no matching frozen retrieval hit: " + authority.path("id").asText());
        }
        for (JsonNode conclusion : expected.get("issueConclusions")) {
            requireRef(conclusion, "issueId", issues, "conclusion issue");
            requireRefs(conclusion, "supportingElementIds", elements, "conclusion supporting element");
            requireRefs(conclusion, "adverseElementIds", elements, "conclusion adverse element");
            requireAuthorityRefs(conclusion, "authorityRefs", expected, conclusion.path("issueId").asText());
            requireAuthorityRefs(conclusion, "counterAuthorityRefs", expected, conclusion.path("issueId").asText());
            Set<String> gapTargets = new HashSet<>(gaps);
            gapTargets.addAll(elements);
            requireRefs(conclusion, "evidenceGapIds", gapTargets, "conclusion evidence gap");
        }
        for (JsonNode gap : expected.get("evidenceGaps")) {
            requireRef(gap, "propositionId", propositions, "gap proposition");
            requireRefs(gap, "elementIds", elements, "gap element");
        }
    }

    private static void requireAuthorityRefs(
            JsonNode conclusion, String field, JsonNode expected, String issueId) {
        for (JsonNode value : conclusion.get(field)) {
            boolean applicable = false;
            for (JsonNode authority : expected.get("authorities")) {
                if (!retrievalId(authority.path("id").asText()).equals(value.asText())) continue;
                for (JsonNode rqId : authority.get("rqIds")) {
                    for (JsonNode rq : expected.get("researchQuestions")) {
                        applicable |= rq.path("id").asText().equals(rqId.asText())
                                && contains(rq.get("issueIds"), issueId);
                    }
                }
            }
            if (!applicable) fail("unknown or wrong-issue conclusion authority reference: " + value.asText());
        }
    }

    private static boolean contains(JsonNode values, String target) {
        for (JsonNode value : values) if (target.equals(value.asText())) return true;
        return false;
    }

    private static Set<String> uniqueField(JsonNode rows, String field, String kind) {
        Set<String> values = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            String value = row.path(field).asText();
            if (!values.add(value)) fail("duplicate " + kind + " ID: " + value);
        }
        return values;
    }

    private static Set<String> uniqueIds(JsonNode rows, String kind) {
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            String id = row.path("id").asText();
            if (!ids.add(id)) fail("duplicate " + kind + " ID: " + id);
        }
        return ids;
    }

    private static Set<String> ids(JsonNode materials, String rowsName, String nestedName, String idName) {
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode material : materials) {
            for (JsonNode row : material.get(rowsName)) {
                for (JsonNode nested : row.get(nestedName)) ids.add(nested.get(idName).asText());
            }
        }
        return ids;
    }

    private static int countNested(JsonNode materials, String rowsName, String nestedName) {
        int count = 0;
        for (JsonNode material : materials) {
            for (JsonNode row : material.get(rowsName)) count += row.get(nestedName).size();
        }
        return count;
    }

    private static void requireUnique(Set<String> values, int inputCount, String kind) {
        if (values.size() != inputCount) fail("duplicate " + kind + " ID");
    }

    private static void requireRefs(JsonNode node, String field, Set<String> targets, String kind) {
        for (JsonNode value : node.get(field)) {
            if (!targets.contains(value.asText())) fail("unknown " + kind + " reference: " + value.asText());
        }
    }

    private static void requireRef(JsonNode node, String field, Set<String> targets, String kind) {
        String value = node.path(field).asText();
        if (!targets.contains(value)) fail("unknown " + kind + " reference: " + value);
    }

    private static String retrievalId(String authorityId) {
        int separator = authorityId.indexOf(":RQ-");
        return separator < 0 ? authorityId : authorityId.substring(0, separator);
    }

    private static void fail(String message) {
        throw new IllegalArgumentException("Invalid Gold case: " + message);
    }
}
