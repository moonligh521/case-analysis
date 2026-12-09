package com.moonligh.caseanalysis.common.core.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ObjectStoragePortTest {

    private final ObjectStoragePort storage = new InMemoryObjectStorage("demo-bucket");

    @Test
    void putThenGetRoundTrip() throws Exception {
        byte[] payload = "hello-ocr".getBytes(StandardCharsets.UTF_8);
        StoredObject stored = storage.put(PutObjectCommand.of(
                "legal-attachments/a.pdf", new ByteArrayInputStream(payload), payload.length, "application/pdf"));
        assertEquals("legal-attachments/a.pdf", stored.objectKey());
        assertEquals("demo-bucket", stored.bucket());
        assertEquals(payload.length, stored.sizeBytes());
        try (InputStream in = storage.get(stored.objectKey())) {
            assertArrayEquals(payload, in.readAllBytes());
        }
    }

    @Test
    void missingObjectFailsClosed() {
        LegalAiException ex = assertThrows(LegalAiException.class, () -> storage.get("missing"));
        assertEquals("OBJECT_NOT_FOUND", ex.getErrorCode());
    }

    @Test
    void presignDownloadMentionsObjectKey() {
        byte[] payload = "x".getBytes(StandardCharsets.UTF_8);
        storage.put(PutObjectCommand.of("k", new ByteArrayInputStream(payload), payload.length, "text/plain"));
        String url = storage.presignDownload("k", Duration.ofMinutes(5));
        assertTrue(url.contains("k"));
    }

    @Test
    void blankObjectKeyIsRejected() {
        LegalAiException ex = assertThrows(
                LegalAiException.class,
                () -> PutObjectCommand.of("  ", new ByteArrayInputStream(new byte[] {1}), 1, "text/plain"));
        assertEquals("INPUT_INVALID", ex.getErrorCode());
    }
}
