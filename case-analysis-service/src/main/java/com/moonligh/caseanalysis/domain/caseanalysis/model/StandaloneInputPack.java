package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.Instant;
import java.util.List;

/** STEP1_NEXT 冻结的独立案情分析输入。 */
public record StandaloneInputPack(
        String sessionId,
        String inputRevision,
        Instant createdAt,
        String summary,
        String analysisFocus,
        String ourRole,
        String goal,
        String p02Readiness,
        List<MaterialArtifactEntry> artifacts,
        List<CaseMaterialFactSet.CaseMaterialFact> materialFacts,
        List<CaseMaterialFactSet.CaseMaterialConflict> conflicts,
        List<String> missingThemes,
        List<String> warnings,
        List<String> unreadableItems,
        List<SourceRef> sourceRefs,
        String court,
        String judge) {

    public StandaloneInputPack {
        createdAt = createdAt == null ? Instant.now() : createdAt;
        summary = summary == null ? "" : summary;
        analysisFocus = analysisFocus == null ? "" : analysisFocus;
        ourRole = ourRole == null ? "" : ourRole;
        goal = goal == null ? "" : goal;
        p02Readiness = p02Readiness == null ? "NOT_CREATED" : p02Readiness;
        artifacts = artifacts == null ? List.of() : List.copyOf(artifacts);
        materialFacts = materialFacts == null ? List.of() : List.copyOf(materialFacts);
        conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
        missingThemes = missingThemes == null ? List.of() : List.copyOf(missingThemes);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        unreadableItems = unreadableItems == null ? List.of() : List.copyOf(unreadableItems);
        sourceRefs = sourceRefs == null ? List.of() : List.copyOf(sourceRefs);
        court = court == null ? "" : court;
        judge = judge == null ? "" : judge;
    }

    public StandaloneInputPack(
            String sessionId,
            String inputRevision,
            Instant createdAt,
            String summary,
            String analysisFocus,
            String ourRole,
            String goal,
            String p02Readiness,
            List<MaterialArtifactEntry> artifacts,
            List<CaseMaterialFactSet.CaseMaterialFact> materialFacts,
            List<CaseMaterialFactSet.CaseMaterialConflict> conflicts,
            List<String> missingThemes,
            List<String> warnings,
            List<String> unreadableItems,
            List<SourceRef> sourceRefs) {
        this(sessionId, inputRevision, createdAt, summary, analysisFocus, ourRole, goal, p02Readiness,
                artifacts, materialFacts, conflicts, missingThemes, warnings, unreadableItems, sourceRefs, "", "");
    }

    /** 旧快照反序列化兼容。 */
    public StandaloneInputPack(
            String sessionId,
            String inputRevision,
            Instant createdAt,
            String summary,
            String analysisFocus,
            List<MaterialArtifactEntry> artifacts,
            List<CaseMaterialFactSet.CaseMaterialFact> materialFacts,
            List<CaseMaterialFactSet.CaseMaterialConflict> conflicts,
            List<String> unreadableItems,
            List<SourceRef> sourceRefs) {
        this(sessionId, inputRevision, createdAt, summary, analysisFocus, "", "",
                "NOT_CREATED", artifacts, materialFacts, conflicts, List.of(), List.of(),
                unreadableItems, sourceRefs, "", "");
    }

}
