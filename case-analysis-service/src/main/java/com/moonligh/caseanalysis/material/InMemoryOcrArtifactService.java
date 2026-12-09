package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** 进程内 P01 版本表。重跑只改目标附件，不触碰兄弟附件 OCR。 */
public final class InMemoryOcrArtifactService implements OcrArtifactService {

    private final InMemoryMaterialCatalog catalog;
    private final ConcurrentHashMap<String, OcrRevision> latest = new ConcurrentHashMap<>();

    public InMemoryOcrArtifactService(InMemoryMaterialCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public OcrRevision submit(String sessionId, String attachmentId) {
        MaterialArtifact artifact = catalog.getLatestArtifact(attachmentId);
        String key = key(sessionId, attachmentId);
        OcrRevision existing = latest.get(key);
        if (existing != null && existing.revision().equals(artifact.artifactRevision())) {
            return existing;
        }
        OcrArtifact ocr = artifact.ocr();
        OcrRevision created = new OcrRevision(
                sessionId,
                attachmentId,
                artifact.artifactRevision(),
                existing == null ? null : existing.revision(),
                OcrRevision.COMPLETED,
                artifact.artifactRevision(),
                ocr == null ? null : ocr.sourceHash());
        latest.put(key, created);
        return created;
    }

    @Override
    public OcrRevision getLatest(String sessionId, String attachmentId) {
        OcrRevision current = latest.get(key(sessionId, attachmentId));
        if (current == null) {
            throw new LegalAiException("OCR_REVISION_NOT_FOUND", "no OCR revision for " + attachmentId);
        }
        return current;
    }

    @Override
    public void rerun(String sessionId, String attachmentId) {
        MaterialArtifact current = catalog.getLatestArtifact(attachmentId);
        OcrArtifact parent = current.ocr();
        if (parent == null) {
            throw new LegalAiException("ARTIFACT_NOT_FOUND", "no OCR artifact for " + attachmentId);
        }
        catalog.recognize(attachmentId, RecognitionOptions.forced(parent));
        submit(sessionId, attachmentId);
    }

    private static String key(String sessionId, String attachmentId) {
        return (sessionId == null ? "" : sessionId) + ":" + (attachmentId == null ? "" : attachmentId);
    }
}
