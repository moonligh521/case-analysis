package com.moonligh.caseanalysis.infra.minio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.core.storage.PutObjectCommand;
import com.moonligh.caseanalysis.common.core.storage.StoredObject;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class MinioObjectStorageAdapterTest {

    @Test
    void putDelegatesToMinioClient() throws Exception {
        MinioClient client = mock(MinioClient.class);
        MinioProperties properties = new MinioProperties();
        properties.setBucket("snail-ai");
        MinioObjectStorageAdapter adapter = new MinioObjectStorageAdapter(client, properties);
        byte[] payload = "pdf".getBytes(StandardCharsets.UTF_8);

        StoredObject stored = adapter.put(PutObjectCommand.of(
                "legal-attachments/a.pdf", new ByteArrayInputStream(payload), payload.length, "application/pdf"));

        verify(client).putObject(any(PutObjectArgs.class));
        assertEquals("legal-attachments/a.pdf", stored.objectKey());
        assertEquals("snail-ai", stored.bucket());
        assertEquals(payload.length, stored.sizeBytes());
    }

    @Test
    void presignDownloadDelegatesToMinioClient() throws Exception {
        MinioClient client = mock(MinioClient.class);
        MinioProperties properties = new MinioProperties();
        properties.setBucket("snail-ai");
        when(client.getPresignedObjectUrl(any())).thenReturn("https://minio/k");
        MinioObjectStorageAdapter adapter = new MinioObjectStorageAdapter(client, properties);

        assertEquals("https://minio/k", adapter.presignDownload("k", Duration.ofMinutes(10)));
    }
}
