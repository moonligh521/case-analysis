package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.common.core.context.TenantContext;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.common.core.storage.ObjectStoragePort;
import com.moonligh.caseanalysis.common.core.storage.PutObjectCommand;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程内材料目录：对象存储绑定、P01 工件 revision、人工确认互相独立。
 */
public final class InMemoryMaterialCatalog implements AttachmentService, MaterialService, MaterialArtifactQuery {

    private final ObjectStoragePort storage;
    private final ConcurrentHashMap<String, UploadCommand> pending = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AttachmentRef> attachments = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Set<MaterialScope>> bindings = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, OcrArtifact> artifactsByRevision = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> revisionBySourceHash = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> latestRevisionByAttachment = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConfirmationBinding> confirmations = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, MaterialJobStatus> jobs = new ConcurrentHashMap<>();
    private final AtomicInteger ocrWrites = new AtomicInteger();

    public InMemoryMaterialCatalog(ObjectStoragePort storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    public int ocrWriteCount() {
        return ocrWrites.get();
    }

    @Override
    public AttachmentRef initiateUpload(UploadCommand command) {
        Objects.requireNonNull(command, "command");
        if (command.fileName() == null || command.fileName().isBlank()) {
            throw new LegalAiException("INPUT_INVALID", "fileName required");
        }
        String attachmentId = UUID.randomUUID().toString().replace("-", "");
        pending.put(attachmentId, command);
        TenantContext.Snapshot ctx = TenantContext.current();
        AttachmentRef ref = new AttachmentRef(
                attachmentId,
                command.fileName(),
                command.contentType(),
                command.sizeBytes(),
                command.sha256(),
                null,
                ctx.userId(),
                ctx.tenantId(),
                Instant.now());
        attachments.put(attachmentId, ref);
        return ref;
    }

    @Override
    public AttachmentRef completeUpload(String attachmentId, UploadCompleteCommand command) {
        Objects.requireNonNull(command, "command");
        AttachmentRef current = requireAttachment(attachmentId);
        UploadCommand initiated = pending.get(attachmentId);
        String fileName = initiated == null ? current.fileName() : initiated.fileName();
        String contentType = firstNonBlank(command.contentType(), current.mediaType(), "application/octet-stream");
        String objectKey;
        String sha256;
        long size;
        if (command.existingObjectKey() != null && !command.existingObjectKey().isBlank()) {
            objectKey = command.existingObjectKey();
            sha256 = firstNonBlank(command.sha256(), current.sha256());
            size = command.sizeBytes() > 0 ? command.sizeBytes() : current.sizeBytes();
        } else {
            if (command.content() == null) {
                throw new LegalAiException("INPUT_INVALID", "upload content required");
            }
            byte[] bytes;
            try {
                bytes = command.content().readAllBytes();
            } catch (Exception ex) {
                throw new LegalAiException("STORAGE_FAILED", "read upload failed", ex);
            }
            sha256 = sha256Hex(bytes);
            if (command.sha256() != null
                    && !command.sha256().isBlank()
                    && !command.sha256().equalsIgnoreCase(sha256)) {
                throw new LegalAiException("HASH_MISMATCH", "sha256 mismatch");
            }
            size = bytes.length;
            objectKey = objectKey(attachmentId, fileName);
            storage.put(PutObjectCommand.of(
                    objectKey, new ByteArrayInputStream(bytes), bytes.length, contentType));
        }
        pending.remove(attachmentId);
        TenantContext.Snapshot ctx = TenantContext.current();
        AttachmentRef completed = new AttachmentRef(
                attachmentId,
                fileName,
                contentType,
                size,
                sha256,
                objectKey,
                firstNonBlank(current.uploader(), ctx.userId()),
                firstNonBlank(current.tenantId(), ctx.tenantId()),
                current.createdAt() == null ? Instant.now() : current.createdAt());
        attachments.put(attachmentId, completed);
        return completed;
    }

    @Override
    public AttachmentRef get(String attachmentId) {
        return requireAttachment(attachmentId);
    }

    @Override
    public AttachmentRef adopt(AttachmentRef ref) {
        Objects.requireNonNull(ref, "ref");
        if (blank(ref.attachmentId())) {
            throw new LegalAiException("INPUT_INVALID", "attachmentId required");
        }
        attachments.putIfAbsent(ref.attachmentId(), ref);
        return attachments.get(ref.attachmentId());
    }

    @Override
    public void bind(AttachmentBindingCommand command) {
        Objects.requireNonNull(command, "command");
        requireAttachment(command.attachmentId());
        if (blank(command.bizType()) || blank(command.bizId())) {
            throw new LegalAiException("INPUT_INVALID", "bizType and bizId required");
        }
        bindings.computeIfAbsent(command.attachmentId(), key -> new CopyOnWriteArraySet<>())
                .add(new MaterialScope(command.bizType(), command.bizId()));
    }

    @Override
    public void unbind(String attachmentId, String bizType, String bizId) {
        Set<MaterialScope> scopes = bindings.get(attachmentId);
        if (scopes != null) {
            scopes.remove(new MaterialScope(bizType, bizId));
        }
    }

    @Override
    public MaterialJobRef recognize(String attachmentId, RecognitionOptions options) {
        requireAttachment(attachmentId);
        Objects.requireNonNull(options, "options");
        OcrArtifact incoming = options.precomputed();
        if (incoming == null) {
            throw new LegalAiException("OCR_ARTIFACT_REQUIRED", "P01 must supply an OcrArtifact");
        }
        String sourceHash = firstNonBlank(incoming.sourceHash(), requireAttachment(attachmentId).sha256());
        String existingRevision = options.forceRecognize() ? null : revisionBySourceHash.get(sourceHash);
        OcrArtifact stored;
        if (existingRevision != null) {
            stored = artifactsByRevision.get(existingRevision);
            if (stored == null) {
                stored = incoming;
            }
        } else {
            String revision = firstNonBlank(incoming.revision(), "ocr:" + sourceHash);
            if (options.forceRecognize()) {
                revision = "ocr:" + sourceHash + ":" + (ocrWrites.get() + 1);
            }
            stored = new OcrArtifact(
                    attachmentId,
                    revision,
                    sourceHash,
                    incoming.status(),
                    incoming.pages(),
                    incoming.metrics());
            artifactsByRevision.put(revision, stored);
            revisionBySourceHash.put(sourceHash, revision);
            ocrWrites.incrementAndGet();
        }
        latestRevisionByAttachment.put(attachmentId, stored.revision());
        String jobId = UUID.randomUUID().toString().replace("-", "");
        MaterialJobStatus status =
                new MaterialJobStatus(jobId, attachmentId, "SUCCEEDED", stored.revision());
        jobs.put(jobId, status);
        return new MaterialJobRef(jobId, attachmentId, status.status(), stored.revision());
    }

    @Override
    public MaterialJobStatus getRecognitionStatus(String jobId) {
        MaterialJobStatus status = jobs.get(jobId);
        if (status == null) {
            throw new LegalAiException("JOB_NOT_FOUND", "job not found: " + jobId);
        }
        return status;
    }

    @Override
    public MaterialArtifact getLatestArtifact(String attachmentId) {
        requireAttachment(attachmentId);
        String revision = latestRevisionByAttachment.get(attachmentId);
        if (revision == null) {
            throw new LegalAiException("ARTIFACT_NOT_FOUND", "no OCR artifact for " + attachmentId);
        }
        return toArtifact(attachmentId, revision);
    }

    @Override
    public void confirm(String attachmentId, MaterialConfirmation confirmation) {
        requireAttachment(attachmentId);
        Objects.requireNonNull(confirmation, "confirmation");
        if (blank(confirmation.confirmedText())) {
            throw new LegalAiException("INPUT_INVALID", "confirmedText required");
        }
        String revision = firstNonBlank(
                confirmation.confirmationRevision(), "confirm:" + attachmentId + ":" + Instant.now().toEpochMilli());
        confirmations.put(
                attachmentId,
                new ConfirmationBinding(
                        new MaterialConfirmation(
                                confirmation.confirmedText(),
                                confirmation.reviewerId(),
                                revision,
                                confirmation.confirmedAt() == null ? Instant.now() : confirmation.confirmedAt()),
                        latestRevisionByAttachment.get(attachmentId)));
    }

    @Override
    public List<MaterialArtifact> listConfirmed(MaterialScope scope) {
        return find(scope, ArtifactQuery.confirmed());
    }

    @Override
    public List<MaterialArtifact> find(MaterialScope scope, ArtifactQuery query) {
        Objects.requireNonNull(scope, "scope");
        ArtifactQuery q = query == null ? ArtifactQuery.all() : query;
        List<MaterialArtifact> out = new ArrayList<>();
        bindings.forEach((attachmentId, scopes) -> {
            if (!scopes.contains(scope)) {
                return;
            }
            String revision = latestRevisionByAttachment.get(attachmentId);
            if (revision == null) {
                return;
            }
            MaterialArtifact artifact = toArtifact(attachmentId, revision);
            if (q.confirmedOnly() && !artifact.confirmed()) {
                return;
            }
            out.add(artifact);
        });
        return List.copyOf(out);
    }

    @Override
    public Optional<MaterialArtifact> findByRevision(String artifactRevision) {
        if (blank(artifactRevision) || !artifactsByRevision.containsKey(artifactRevision)) {
            return Optional.empty();
        }
        return latestRevisionByAttachment.entrySet().stream()
                .filter(entry -> artifactRevision.equals(entry.getValue()))
                .map(entry -> toArtifact(entry.getKey(), artifactRevision))
                .findFirst()
                .or(() -> Optional.of(toArtifact(artifactsByRevision.get(artifactRevision).attachmentId(), artifactRevision)));
    }

    @Override
    public Optional<MaterialArtifact> findLatest(String attachmentId) {
        if (blank(attachmentId)) {
            return Optional.empty();
        }
        String revision = latestRevisionByAttachment.get(attachmentId);
        if (revision == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(toArtifact(attachmentId, revision));
        } catch (LegalAiException ex) {
            return Optional.empty();
        }
    }

    private MaterialArtifact toArtifact(String attachmentId, String revision) {
        OcrArtifact ocr = artifactsByRevision.get(revision);
        if (ocr == null) {
            throw new LegalAiException("ARTIFACT_NOT_FOUND", "revision not found: " + revision);
        }
        ConfirmationBinding binding = confirmations.get(attachmentId);
        MaterialConfirmation confirmation =
                binding != null && revision.equals(binding.artifactRevision()) ? binding.confirmation() : null;
        return new MaterialArtifact(
                attachmentId,
                revision,
                ocr,
                confirmation != null,
                confirmation == null ? null : confirmation.confirmationRevision(),
                confirmation == null ? null : confirmation.confirmedText(),
                requireAttachment(attachmentId).fileName());
    }

    private record ConfirmationBinding(
            MaterialConfirmation confirmation,
            String artifactRevision) {}

    private AttachmentRef requireAttachment(String attachmentId) {
        if (blank(attachmentId)) {
            throw new LegalAiException("INPUT_INVALID", "attachmentId required");
        }
        AttachmentRef ref = attachments.get(attachmentId);
        if (ref == null) {
            throw new LegalAiException("ATTACHMENT_NOT_FOUND", "attachment not found: " + attachmentId);
        }
        return ref;
    }

    private static String objectKey(String attachmentId, String fileName) {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String safe = fileName == null ? "unnamed" : fileName.replaceAll("[\\\\/\\s]+", "_");
        if (safe.length() > 80) {
            safe = safe.substring(safe.length() - 80);
        }
        return "legal-attachments/" + date + "/" + attachmentId + "_" + safe;
    }

    static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new LegalAiException("HASH_FAILED", "sha256 failed", ex);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (!blank(value)) {
                return value;
            }
        }
        return null;
    }
}
