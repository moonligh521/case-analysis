package com.moonligh.caseanalysis.service.attachment;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import io.minio.ComposeObjectArgs;
import io.minio.ComposeSource;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import com.moonligh.caseanalysis.infra.minio.MinioProperties;

/** 2GB 级材料的分块入口：每片流式直传对象存储，服务端仅保存校验与对象引用。 */
@Service
@RequiredArgsConstructor
public class ResumableMaterialUploadService {
    private static final long MAX_PART_BYTES = 16L * 1024 * 1024;
    private final JdbcTemplate jdbc;
    private final MinioClient minio;
    private final MinioProperties minioProperties;
    private final AttachmentService attachmentService;
    private final ObjectMapper objectMapper;
    private final ResumableUploadCompletionGate completionGate = new ResumableUploadCompletionGate();

    @Transactional
    public Map<String, Object> create(String fileName, String contentType, int totalParts, long totalBytes) {
        if (!StringUtils.hasText(fileName) || totalParts < 1 || totalParts > 20_000 || totalBytes < 1 || totalBytes > 2L * 1024 * 1024 * 1024) {
            throw new IllegalArgumentException("分块上传参数非法（单文件最大 2GB、最多 20000 片）");
        }
        String id = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO legal_material_upload_session(upload_id,file_name,content_type,total_parts,total_bytes,status) VALUES(?,?,?,?,?,'UPLOADING')",
                id, fileName, contentType, totalParts, totalBytes);
        return Map.of("uploadId", id, "totalParts", totalParts, "maxPartBytes", 16 * 1024 * 1024);
    }

    public Map<String, Object> uploadPart(String uploadId, int partNo, String sha256, MultipartFile file) {
        Session session = require(uploadId);
        if (!"UPLOADING".equals(session.status()) || partNo < 1 || partNo > session.totalParts() || file == null || file.isEmpty() || file.getSize() > MAX_PART_BYTES) throw new IllegalArgumentException("上传分片状态、序号或大小非法（单片最大16MB）");
        String actual = hash(file);
        if (StringUtils.hasText(sha256) && !actual.equalsIgnoreCase(sha256.trim())) throw new IllegalArgumentException("分片哈希校验失败");
        String object = partKey(uploadId, partNo);
        try (InputStream in = file.getInputStream()) {
            minio.putObject(PutObjectArgs.builder().bucket(minioProperties.getBucket()).object(object)
                    .stream(in, file.getSize(), -1).contentType("application/octet-stream").build());
        } catch (Exception e) { throw new IllegalStateException("分片写入对象存储失败", e); }
        jdbc.update("INSERT INTO legal_material_upload_part(upload_id,part_no,size_bytes,sha256,object_key) VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE size_bytes=VALUES(size_bytes),sha256=VALUES(sha256),object_key=VALUES(object_key)",
                uploadId, partNo, file.getSize(), actual, object);
        return progress(uploadId);
    }

    @Transactional
    public Map<String, Object> complete(String uploadId) {
        Session session = require(uploadId);
        if ("COMPLETED".equals(session.status())) return Map.of("uploadId", uploadId, "status", "COMPLETED", "storageKey", session.storageKey(), "fileName", session.fileName(), "contentType", session.contentType() == null ? "application/octet-stream" : session.contentType());
        if (!"UPLOADING".equals(session.status())) throw new IllegalStateException("上传会话不可完成：" + session.status());
        List<Part> parts = jdbc.query("SELECT part_no,size_bytes,object_key FROM legal_material_upload_part WHERE upload_id=? ORDER BY part_no",
                (rs, row) -> new Part(rs.getInt(1), rs.getLong(2), rs.getString(3)), uploadId);
        if (parts.size() != session.totalParts() || parts.stream().mapToInt(Part::number).sum() != session.totalParts() * (session.totalParts() + 1) / 2)
            throw new IllegalStateException("分片尚未上传完整");
        long bytes = parts.stream().mapToLong(Part::size).sum();
        if (bytes != session.totalBytes()) throw new IllegalStateException("分片总大小校验失败");
        String target = finalKey(uploadId, session.fileName());
        try {
            List<ComposeSource> sources = new ArrayList<>();
            for (Part part : parts) sources.add(ComposeSource.builder().bucket(minioProperties.getBucket()).object(part.objectKey()).build());
            minio.composeObject(ComposeObjectArgs.builder().bucket(minioProperties.getBucket()).object(target).sources(sources).build());
        } catch (Exception e) { throw new IllegalStateException("合并上传分片失败", e); }
        jdbc.update("UPDATE legal_material_upload_session SET status='COMPLETED',storage_key=? WHERE upload_id=? AND status='UPLOADING'", target, uploadId);
        return Map.of("uploadId", uploadId, "status", "COMPLETED", "storageKey", target, "fileName", session.fileName(), "contentType", session.contentType() == null ? "application/octet-stream" : session.contentType(), "bytes", bytes);
    }

    /**
     * Completes composition and OCR registration exactly once per durable upload session.
     * The row lock provides cross-instance serialization; the fixed stripe gate bounds local contention state.
     */
    @Transactional
    public Map<String, Object> completeAndRegister(String uploadId) {
        if (!StringUtils.hasText(uploadId)) {
            throw new IllegalArgumentException("uploadId 不能为空");
        }
        Map<String, Object> response = completionGate.complete(
                uploadId,
                this::readCompletionForUpdate,
                this::writeCompletion,
                () -> {
                    Map<String, Object> completed = complete(uploadId);
                    AttachmentUploadRes attachment = attachmentService.registerObjectForOcr(
                            String.valueOf(completed.get("storageKey")),
                            String.valueOf(completed.get("fileName")),
                            String.valueOf(completed.get("contentType")));
                    Map<String, Object> created = new java.util.LinkedHashMap<>(completed);
                    created.put("attachment", attachment);
                    return created;
                });
        Object attachment = response.get("attachment");
        if (attachment instanceof AttachmentUploadRes uploaded
                && StringUtils.hasText(uploaded.getAttachmentId())) {
            attachmentService.ensureObjectOcrScheduled(uploaded.getAttachmentId());
        }
        return response;
    }

    private Map<String, Object> readCompletionForUpdate(String uploadId) {
        List<String> rows = jdbc.query(
                "SELECT completion_response_json FROM legal_material_upload_session WHERE upload_id=? FOR UPDATE",
                (rs, row) -> rs.getString(1),
                uploadId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("上传会话不存在");
        }
        String json = rows.get(0);
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            Map<String, Object> response =
                    objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            Object attachment = response.get("attachment");
            if (attachment != null) {
                response.put("attachment", objectMapper.convertValue(attachment, AttachmentUploadRes.class));
            }
            return response;
        } catch (Exception e) {
            throw new IllegalStateException("上传完成记录损坏", e);
        }
    }

    private void writeCompletion(String uploadId, Map<String, Object> response) {
        try {
            String json = objectMapper.writeValueAsString(response);
            int updated = jdbc.update(
                    "UPDATE legal_material_upload_session SET completion_response_json=? "
                            + "WHERE upload_id=? AND completion_response_json IS NULL",
                    json,
                    uploadId);
            if (updated != 1) {
                throw new IllegalStateException("上传完成记录并发写入失败");
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("上传完成记录持久化失败", e);
        }
    }

    public Map<String, Object> progress(String uploadId) {
        Session s = require(uploadId);
        Long bytes = jdbc.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM legal_material_upload_part WHERE upload_id=?", Long.class, uploadId);
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM legal_material_upload_part WHERE upload_id=?", Integer.class, uploadId);
        return Map.of("uploadId", uploadId, "status", s.status(), "uploadedParts", count, "totalParts", s.totalParts(), "uploadedBytes", bytes, "totalBytes", s.totalBytes());
    }
    private Session require(String id) { return jdbc.query("SELECT file_name,content_type,total_parts,total_bytes,status,storage_key FROM legal_material_upload_session WHERE upload_id=?", (rs,row)->new Session(rs.getString(1),rs.getString(2),rs.getInt(3),rs.getLong(4),rs.getString(5),rs.getString(6)), id).stream().findFirst().orElseThrow(()->new IllegalArgumentException("上传会话不存在")); }
    private String hash(MultipartFile part) { try (InputStream in=part.getInputStream()) { MessageDigest md=MessageDigest.getInstance("SHA-256"); byte[] b=new byte[8192]; for(int n;(n=in.read(b))>=0;) md.update(b,0,n); StringBuilder s=new StringBuilder(); for(byte v:md.digest()) s.append(String.format("%02x",v)); return s.toString(); } catch(Exception e){throw new IllegalStateException("分片校验失败",e);} }
    private String partKey(String id,int n){ return prefix()+"/multipart/"+id+"/"+String.format("%05d",n); }
    private String finalKey(String id,String name){ return prefix()+"/"+LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)+"/"+id+"_"+name.replaceAll("[\\\\/\\s]+","_"); }
    private String prefix(){ return StringUtils.hasText(minioProperties.getAttachmentObjectPrefix()) ? minioProperties.getAttachmentObjectPrefix().replaceAll("/+$","") : "legal-attachments"; }
    private record Session(String fileName,String contentType,int totalParts,long totalBytes,String status,String storageKey) {} private record Part(int number,long size,String objectKey) {}
}
