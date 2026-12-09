package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.moonligh.caseanalysis.material.ArtifactQuery;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialAttachmentRef;
import com.moonligh.caseanalysis.material.MaterialAtomicFact;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.MaterialScope;
import com.moonligh.caseanalysis.service.p01p02.ConfirmedMaterialArtifactFactory;
import java.util.List;
import java.util.Optional;

/** Frozen lowest-level material ports; all extraction and P03 compilation remain production code. */
final class GoldMaterialFixture {
    private GoldMaterialFixture() {}

    static MaterialArtifact artifact(CaseAnalysisGoldCase.ConfirmedMaterial material) {
        List<ConfirmedMaterialArtifactFactory.ConfirmedPage> pages = material.pages().stream()
                .map(page -> new ConfirmedMaterialArtifactFactory.ConfirmedPage(
                        page.pageNo(), page.text(), page.status()))
                .toList();
        return new ConfirmedMaterialArtifactFactory()
                .create(material.materialId(), material.fileName(), pages);
    }

    record Artifacts(List<MaterialArtifact> values) implements MaterialArtifactQuery {
        Artifacts {
            values = List.copyOf(values);
        }

        @Override
        public List<MaterialArtifact> find(MaterialScope scope, ArtifactQuery query) {
            return values;
        }

        @Override
        public Optional<MaterialArtifact> findByRevision(String artifactRevision) {
            return values.stream().filter(value -> value.artifactRevision().equals(artifactRevision)).findFirst();
        }

        @Override
        public Optional<MaterialArtifact> findLatest(String attachmentId) {
            return values.stream().filter(value -> value.attachmentId().equals(attachmentId)).findFirst();
        }
    }

    record Facts(CaseMaterialFactSet value) implements MaterialFactQuery {
        @Override
        public String coverageStatus(String attachmentId, String materialVersion) {
            return "COMPLETE";
        }

        @Override
        public List<MaterialAtomicFact> findFactsByIds(List<String> factIds, int limit) {
            return List.of();
        }

        @Override
        public List<String> findFactIdsForAttachments(List<String> attachmentIds, int limit) {
            return List.of();
        }

        @Override
        public CaseMaterialFactSet rebuildCaseFactSet(
                String sessionId, List<MaterialAttachmentRef> attachments, String analysisFocus) {
            return value;
        }

        @Override
        public CaseMaterialFactSet findLatestCaseFactSet(String sessionId) {
            return value;
        }
    }
}
