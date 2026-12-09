package com.moonligh.caseanalysis.service.caseanalysis.projection;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Closed field-role contract shared by result projectors and deterministic assertion validators. */
public final class ProjectionAssertionFieldContract {
    public enum FieldRole {
        ASSERTION,
        QUOTED,
        NON_ASSERTION,
        METADATA,
        UNKNOWN
    }

    private static final Map<String, Spec> SPECS = Map.of(
            "judgment", new Spec(
                    JudgmentConclusionProjector.ASSERTION_FIELDS,
                    JudgmentConclusionProjector.QUOTED_FIELDS,
                    JudgmentConclusionProjector.NON_ASSERTION_FIELDS),
            "lawApply", new Spec(
                    LawApplicationProjector.ASSERTION_FIELDS,
                    LawApplicationProjector.QUOTED_FIELDS,
                    LawApplicationProjector.NON_ASSERTION_FIELDS),
            "opinion", new Spec(
                    OpinionConclusionProjector.ASSERTION_FIELDS,
                    OpinionConclusionProjector.QUOTED_FIELDS,
                    OpinionConclusionProjector.NON_ASSERTION_FIELDS),
            "evidence", new Spec(
                    P09EvidenceMatrixProjector.ASSERTION_FIELDS,
                    P09EvidenceMatrixProjector.QUOTED_FIELDS,
                    P09EvidenceMatrixProjector.NON_ASSERTION_FIELDS),
            "extend", new Spec(
                    ExtensionQuestionProjector.ASSERTION_FIELDS,
                    ExtensionQuestionProjector.QUOTED_FIELDS,
                    ExtensionQuestionProjector.NON_ASSERTION_FIELDS));

    private ProjectionAssertionFieldContract() {}

    public static FieldRole role(String projection, Object field) {
        String name = String.valueOf(field);
        if (metadataField(name)) return FieldRole.METADATA;
        if (quotedField(name)) return FieldRole.QUOTED;
        Spec spec = SPECS.get(projection);
        if (spec == null) return FieldRole.UNKNOWN;
        if (spec.assertions().contains(name)) return FieldRole.ASSERTION;
        if (spec.quoted().contains(name)) return FieldRole.QUOTED;
        if (spec.nonAssertions().contains(name)) return FieldRole.NON_ASSERTION;
        return FieldRole.UNKNOWN;
    }

    public static Set<String> assertionFields(String projection) {
        Spec spec = SPECS.get(projection);
        return spec == null ? Set.of() : spec.assertions();
    }

    public static Set<String> quotedFields(String projection) {
        Spec spec = SPECS.get(projection);
        return spec == null ? Set.of() : spec.quoted();
    }

    public static Set<String> nonAssertionFields(String projection) {
        Spec spec = SPECS.get(projection);
        return spec == null ? Set.of() : spec.nonAssertions();
    }

    public static boolean excludedNestedField(Object field) {
        String value = String.valueOf(field);
        return metadataField(value) || quotedField(value);
    }

    private static boolean quotedField(String field) {
        String value = normalized(field);
        return value.equals("partyarguments")
                || value.equals("opposingclaim")
                || value.equals("claimant")
                || value.equals("respondent")
                || value.endsWith("quote");
    }

    private static boolean metadataField(String field) {
        String value = normalized(field);
        return value.endsWith("id")
                || value.endsWith("ids")
                || value.equals("revision")
                || value.endsWith("revision")
                || value.startsWith("source")
                || value.startsWith("evidence")
                || value.startsWith("authority")
                || value.startsWith("citation")
                || value.startsWith("provenance")
                || value.equals("origin")
                || value.equals("locator")
                || value.equals("metadata");
    }

    private static String normalized(String field) {
        return field.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    private record Spec(
            Set<String> assertions,
            Set<String> quoted,
            Set<String> nonAssertions) {}
}
