package com.moonligh.caseanalysis.common.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ArtifactRefTest {

    @Test
    void keepsStorageCoordinates() {
        ArtifactRef ref = new ArtifactRef(
                "att-1",
                "legal-attachments/att-1.pdf",
                "demo-bucket",
                "application/pdf",
                12L,
                "abc");
        assertEquals("att-1", ref.attachmentId());
        assertEquals("legal-attachments/att-1.pdf", ref.objectKey());
        assertEquals("demo-bucket", ref.bucket());
        assertEquals(12L, ref.sizeBytes());
        assertEquals("abc", ref.checksum());
    }
}
