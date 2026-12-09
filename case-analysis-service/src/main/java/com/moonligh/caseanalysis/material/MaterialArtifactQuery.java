package com.moonligh.caseanalysis.material;

import java.util.List;
import java.util.Optional;

/** analysis / draft 获取已确认材料的唯一入口。 */
public interface MaterialArtifactQuery {

    List<MaterialArtifact> find(MaterialScope scope, ArtifactQuery query);

    Optional<MaterialArtifact> findByRevision(String artifactRevision);

    Optional<MaterialArtifact> findLatest(String attachmentId);

    default MaterialSelection selection(String attachmentId) {
        return MaterialSelection.related();
    }
}
