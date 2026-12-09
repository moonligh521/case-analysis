package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.infra.minio.MinioProperties;
import io.minio.MinioClient;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class ResumableMaterialUploadServiceCompletionTest {

    @Test
    void sequentialUnknownResponseRetryReplaysPersistedAttachment() {
        Fixture fixture = fixture();

        Map<String, Object> first = fixture.service.completeAndRegister("upload-1");
        Map<String, Object> retry = fixture.service.completeAndRegister("upload-1");

        assertEquals("attachment-1", ((AttachmentUploadRes) first.get("attachment")).getAttachmentId());
        assertEquals("attachment-1", ((AttachmentUploadRes) retry.get("attachment")).getAttachmentId());
        assertEquals(1, fixture.registrations.get());
        verify(fixture.attachmentService, times(2)).ensureObjectOcrScheduled("attachment-1");
    }

    @Test
    void concurrentCompleteRegistersOcrExactlyOnce() throws Exception {
        Fixture fixture = fixture();
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<Map<String, Object>>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 16; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return fixture.service.completeAndRegister("upload-1");
                }));
            }
            start.countDown();
            for (var future : futures) {
                assertEquals(
                        "attachment-1",
                        ((AttachmentUploadRes) future.get().get("attachment")).getAttachmentId());
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, fixture.registrations.get());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Fixture fixture() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AttachmentService attachmentService = mock(AttachmentService.class);
        ObjectMapper objectMapper = new ObjectMapper();
        AtomicReference<String> persisted = new AtomicReference<>();
        AtomicInteger registrations = new AtomicInteger();

        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    RowMapper mapper = invocation.getArgument(1);
                    if (sql.startsWith("SELECT completion_response_json")) {
                        return Collections.singletonList(persisted.get());
                    }
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn("案卷.pdf");
                    when(rs.getString(2)).thenReturn("application/pdf");
                    when(rs.getInt(3)).thenReturn(1);
                    when(rs.getLong(4)).thenReturn(10L);
                    when(rs.getString(5)).thenReturn("COMPLETED");
                    when(rs.getString(6)).thenReturn("legal-attachments/upload-1.pdf");
                    return List.of(mapper.mapRow(rs, 0));
                });
        when(jdbc.update(anyString(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    if (sql.startsWith("UPDATE legal_material_upload_session SET completion_response_json")) {
                        persisted.set(String.valueOf((Object) invocation.getArgument(1)));
                    }
                    return 1;
                });
        when(attachmentService.registerObjectForOcr(anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    AttachmentUploadRes response = new AttachmentUploadRes();
                    response.setAttachmentId("attachment-" + registrations.incrementAndGet());
                    response.setFileName("案卷.pdf");
                    return response;
                });

        ResumableMaterialUploadService service = new ResumableMaterialUploadService(
                jdbc,
                mock(MinioClient.class),
                new MinioProperties(),
                attachmentService,
                objectMapper);
        return new Fixture(service, attachmentService, registrations);
    }

    private record Fixture(
            ResumableMaterialUploadService service,
            AttachmentService attachmentService,
            AtomicInteger registrations) {}
}
