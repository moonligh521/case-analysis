package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CanonicalEvidenceType;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.TortLogicValidator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CanonicalEvidenceVocabularyTest {
    @Test
    void validatorSemanticTypesAreProducedByProductionClassifier() {
        Set<?> actuallyClassified = List.of(
                        material("EVENT", Map.of(
                                "beforeEvent", "碰撞", "afterEvent", "受伤", "eventTime", "2026-01-01")),
                        material("CAUSATION", Map.of("mechanism", "外力直接造成骨折")))
                .stream().map(CaseFactSemanticClassifier::classify)
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(actuallyClassified.containsAll(TortLogicValidator.referencedSemanticTypes()));
    }

    @Test
    void evidenceProjectorAndValidatorUseCentralVocabulary() throws Exception {
        Set<String> producer = Set.of(
                CanonicalEvidenceType.ATTACHMENT.code(),
                CanonicalEvidenceType.FACT.code(),
                CanonicalEvidenceType.STATUTE.code(),
                CanonicalEvidenceType.CASE.code());
        assertTrue(producer.containsAll(EvidenceSnapshotProjector.producedEvidenceTypes()));
        String projector = Files.readString(Path.of(
                "src/main/java/com/moonligh/caseanalysis/service/caseanalysis/quality/EvidenceSnapshotProjector.java"));
        for (String type : producer) {
            assertTrue(!projector.contains("\"" + type + "\""),
                    "projector hardcodes canonical evidence type " + type);
        }
    }

    @Test
    void validatorsDoNotHardcodeCanonicalSemanticOrEvidenceTypes() throws Exception {
        for (String path : List.of(
                "src/main/java/com/moonligh/caseanalysis/service/caseanalysis/quality/p11/TortLogicValidator.java",
                "src/main/java/com/moonligh/caseanalysis/service/caseanalysis/quality/p11/ContractLogicValidator.java")) {
            String source = Files.readString(Path.of(path));
            for (var type : TortLogicValidator.referencedSemanticTypes()) {
                assertTrue(!source.contains("\"" + type.code() + "\""),
                        path + " hardcodes semantic type " + type);
            }
            for (String type : EvidenceSnapshotProjector.producedEvidenceTypes()) {
                assertTrue(!source.contains("\"" + type + "\""),
                        path + " hardcodes evidence type " + type);
            }
        }
    }

    private static CaseMaterialFactSet.CaseMaterialFact material(String type, Map<String, Object> payload) {
        return new CaseMaterialFactSet.CaseMaterialFact(
                "fact", type, "key", payload,
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "attachment", "材料.pdf", 1, 1, "segment", "原文", "0.9")));
    }
}
