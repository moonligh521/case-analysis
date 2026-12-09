package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.common.core.storage.ObjectStoragePort;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevision;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 生产材料目录：对象落 MinIO，确认稿读 JDBC；进程内仍缓存本次 OCR revision。
 */
public final class PersistentMaterialCatalog implements AttachmentService, MaterialService, MaterialArtifactQuery {

    private final InMemoryMaterialCatalog memory;
    private final MaterialUserRevisionService revisions;
    private final MaterialConfirmationService confirmations;

    public PersistentMaterialCatalog(ObjectStoragePort storage, MaterialUserRevisionService revisions) {
        this(storage, revisions, null);
    }

    public PersistentMaterialCatalog(
            ObjectStoragePort storage,
            MaterialUserRevisionService revisions,
            MaterialConfirmationService confirmations) {
        this.memory = new InMemoryMaterialCatalog(storage);
        this.revisions = Objects.requireNonNull(revisions, "revisions");
        this.confirmations = confirmations;
    }

    @Override
    public AttachmentRef initiateUpload(UploadCommand command) {
        return memory.initiateUpload(command);
    }

    @Override
    public AttachmentRef completeUpload(String attachmentId, UploadCompleteCommand command) {
        return memory.completeUpload(attachmentId, command);
    }

    @Override
    public AttachmentRef get(String attachmentId) {
        return memory.get(attachmentId);
    }

    @Override
    public AttachmentRef adopt(AttachmentRef ref) {
        return memory.adopt(ref);
    }

    @Override
    public void bind(AttachmentBindingCommand command) {
        memory.bind(command);
    }

    @Override
    public void unbind(String attachmentId, String bizType, String bizId) {
        memory.unbind(attachmentId, bizType, bizId);
    }

    @Override
    public MaterialJobRef recognize(String attachmentId, RecognitionOptions options) {
        return memory.recognize(attachmentId, options);
    }

    @Override
    public MaterialJobStatus getRecognitionStatus(String jobId) {
        return memory.getRecognitionStatus(jobId);
    }

    @Override
    public MaterialArtifact getLatestArtifact(String attachmentId) {
        return findLatest(attachmentId)
                .orElseThrow(() -> new com.moonligh.caseanalysis.common.core.exception.LegalAiException(
                        "ARTIFACT_NOT_FOUND", "no OCR artifact for " + attachmentId));
    }

    @Override
    public void confirm(String attachmentId, MaterialConfirmation confirmation) {
        memory.confirm(attachmentId, confirmation);
    }

    @Override
    public List<MaterialArtifact> listConfirmed(MaterialScope scope) {
        return find(scope, ArtifactQuery.confirmed());
    }

    @Override
    public List<MaterialArtifact> find(MaterialScope scope, ArtifactQuery query) {
        return memory.find(scope, query).stream()
                .map(this::withJdbcConfirmation)
                .filter(artifact -> query == null || !query.confirmedOnly() || artifact.confirmed())
                .toList();
    }

    @Override
    public Optional<MaterialArtifact> findByRevision(String artifactRevision) {
        return memory.findByRevision(artifactRevision).map(this::withJdbcConfirmation);
    }

    @Override
    public Optional<MaterialArtifact> findLatest(String attachmentId) {
        if (attachmentId == null || attachmentId.isBlank()) {
            return Optional.empty();
        }
        Optional<MaterialArtifact> mem = memory.findLatest(attachmentId);
        Optional<MaterialUserRevision> rev = revisions.current(attachmentId);
        if (mem.isPresent()) {
            return Optional.of(withJdbcConfirmation(mem.get(), rev));
        }
        if (rev.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(stubConfirmed(attachmentId, rev.get(), fileNameOf(attachmentId)));
    }

    @Override
    public MaterialSelection selection(String attachmentId) {
        return confirmations == null
                ? MaterialSelection.related()
                : confirmations.latestSelection(attachmentId);
    }

    private MaterialArtifact withJdbcConfirmation(MaterialArtifact artifact) {
        return withJdbcConfirmation(artifact, revisions.current(artifact.attachmentId()));
    }

    private MaterialArtifact withJdbcConfirmation(
            MaterialArtifact artifact, Optional<MaterialUserRevision> rev) {
        if (rev == null || rev.isEmpty()) {
            return artifact;
        }
        MaterialUserRevision confirmation = rev.get();
        String confirmedText = confirmation.getConfirmedText();
        if (confirmedText == null || confirmedText.isBlank()) {
            return artifact;
        }
        String sourcePipeline = confirmation.getSourcePipelineVersion();
        // 历史竞态可能写入空 pipeline：有确认稿时绑定到当前 OCR revision，避免 STEP1 误拦。
        if (sourcePipeline == null || sourcePipeline.isBlank()) {
            return new MaterialArtifact(
                    artifact.attachmentId(),
                    artifact.artifactRevision(),
                    artifact.ocr(),
                    true,
                    "confirm:" + artifact.attachmentId() + ":" + confirmation.getRevisionNo(),
                    confirmedText,
                    artifact.fileName());
        }
        if (!Objects.equals(artifact.artifactRevision(), sourcePipeline)) {
            return new MaterialArtifact(
                    artifact.attachmentId(),
                    artifact.artifactRevision(),
                    artifact.ocr(),
                    false,
                    null,
                    null,
                    artifact.fileName());
        }
        return new MaterialArtifact(
                artifact.attachmentId(),
                artifact.artifactRevision(),
                artifact.ocr(),
                true,
                "confirm:" + artifact.attachmentId() + ":" + confirmation.getRevisionNo(),
                confirmedText,
                artifact.fileName());
    }

    private MaterialArtifact stubConfirmed(String attachmentId, MaterialUserRevision rev, String fileName) {
        String revision = rev.getSourcePipelineVersion();
        boolean matchesArtifactRevision = revision != null && revision.startsWith("ocr:");
        if (!matchesArtifactRevision && rev.getConfirmedText() != null && !rev.getConfirmedText().isBlank()) {
            // 空 pipeline 的历史确认稿：用稳定 stub revision，仍视为已确认。
            return new MaterialArtifact(
                    attachmentId,
                    "ocr:" + attachmentId,
                    null,
                    true,
                    "confirm:" + attachmentId + ":" + rev.getRevisionNo(),
                    rev.getConfirmedText(),
                    fileName);
        }
        return new MaterialArtifact(
                attachmentId,
                matchesArtifactRevision ? revision : "ocr:" + attachmentId,
                null,
                matchesArtifactRevision,
                matchesArtifactRevision ? "confirm:" + attachmentId + ":" + rev.getRevisionNo() : null,
                matchesArtifactRevision ? rev.getConfirmedText() : null,
                fileName);
    }

    private String fileNameOf(String attachmentId) {
        try {
            return memory.get(attachmentId).fileName();
        } catch (RuntimeException ignored) {
            return "";
        }
    }
}
