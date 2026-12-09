package com.moonligh.caseanalysis.service.caseanalysis.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RepairArtifactServiceTest {

    @Test
    void saveIsIdempotentAndPatchCannotReplaceSource() {
        RepairArtifactService service = new RepairArtifactService();
        var first = service.save("job-1", RepairArtifactService.SOURCE, "original");
        var second = service.save("job-1", RepairArtifactService.SOURCE, "original");
        assertEquals(first.artifactId(), second.artifactId());
        assertEquals(first.artifactId(), service.requireSource("job-1").artifactId());
        assertThrows(
                IllegalArgumentException.class,
                () -> service.save("job-1", RepairArtifactService.PATCH, "original"));
        var patch = service.save("job-1", RepairArtifactService.PATCH, "patched-node-only");
        assertEquals(RepairArtifactService.PATCH, patch.kind());
    }
}
