package com.moonligh.caseanalysis.material;

/** P01 OCR 工件版本。失败只允许重跑 P01，不得用总结掩盖。 */
public interface OcrArtifactService {

    OcrRevision submit(String sessionId, String attachmentId);

    OcrRevision getLatest(String sessionId, String attachmentId);

    void rerun(String sessionId, String attachmentId);
}
