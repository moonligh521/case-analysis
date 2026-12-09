package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import java.util.List;
import java.util.Optional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 附件上传、解析与起草摘录。
 */
public interface AttachmentService {

    /** 文书起草：上传 + 解析 + 自动润色（单文件 ≤20MB） */
    AttachmentUploadRes uploadAndExtract(MultipartFile file);

    /** 案情证据：上传 + 识别（不润色，单文件 ≤100MB）；识别不到的页写入 message / unreadablePages */
    AttachmentUploadRes uploadAndRecognize(MultipartFile file);

    /** 同上；forceRecognize=true 跳过 hash 缓存 */
    default AttachmentUploadRes uploadAndRecognize(MultipartFile file, boolean forceRecognize) {
        return uploadAndRecognize(file);
    }

    /** 分块上传对象完成后注册为附件并投递页段 OCR。 */
    default AttachmentUploadRes registerObjectForOcr(String storageKey, String fileName, String contentType) {
        throw new UnsupportedOperationException("当前附件服务不支持对象引用 OCR");
    }
    /** Ensure a persisted OCR shard queue has an active runner; safe for completion replay. */
    default void ensureObjectOcrScheduled(String attachmentId) {}
    default void resumeObjectOcr(String attachmentId) { throw new UnsupportedOperationException("当前附件服务不支持对象 OCR 恢复"); }
    default void cancelObjectOcr(String attachmentId) { throw new UnsupportedOperationException("当前附件服务不支持对象 OCR 取消"); }

    /**
     * 附件从案情分析会话移除时取消尚未完成的识别和确认后整理。
     * 原始附件与共享 OCR 缓存不在此操作中删除。
     */
    default void cancelForAnalysis(String attachmentId) { cancelObjectOcr(attachmentId); }

    default java.util.Map<String, Object> ocrProgress(String attachmentId) {
        return java.util.Map.of("attachmentId", attachmentId == null ? "" : attachmentId, "shards", List.of());
    }

    Optional<AttachmentRecord> find(String attachmentId);

    /** 后台修复编排专用：从当前确认稿和材料卡重建同步包，不触发 OCR。 */
    default AttachmentSyncPack rebuildSyncPack(String attachmentId) { return null; }

    /** 查询材料整理状态（支持 PENDING 异步） */
    AttachmentUploadRes organizeStatus(String attachmentId);

    /** 用户核对 OCR 原文后，保存确认稿并生成仅供后续模型使用的上下文整理稿。 */
    AttachmentUploadRes confirmForAnalysis(String sessionId, String attachmentId, String confirmedText, String reviewerId);

    default AttachmentUploadRes confirmForAnalysis(
            String sessionId, String attachmentId, String confirmedText, String reviewerId, String actionId) {
        return confirmForAnalysis(sessionId, attachmentId, confirmedText, reviewerId);
    }

    default AttachmentUploadRes confirmForAnalysis(
            String sessionId,
            String attachmentId,
            String confirmedText,
            String reviewerId,
            String fileRelevance,
            String materialVersion) {
        return confirmForAnalysis(sessionId, attachmentId, confirmedText, reviewerId);
    }

    default AttachmentUploadRes p01Report(String attachmentId) {
        throw new UnsupportedOperationException("当前附件服务不支持 P01 报告");
    }

    default com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate decideField(
            String attachmentId,
            String materialVersion,
            String candidateId,
            String action,
            String correctedValue,
            String reason,
            String reviewerId) {
        throw new UnsupportedOperationException("当前附件服务不支持字段确认");
    }

    default java.util.List<com.moonligh.caseanalysis.service.p01p02.SupportedMaterialFact> confirmMaterialFacts(
            String attachmentId,
            String materialVersion,
            java.util.List<String> candidateIds,
            String reviewerId) {
        throw new UnsupportedOperationException("当前附件服务不支持材料事实确认");
    }

    /**
     * 将附件最终正文（润色稿）拼成「【附件摘录】」块，供起草合并进案情。
     * E3：预算内追加 chunk；E4-A：预算内追加缺失 TABLE/FORM 元素。
     */
    String buildExcerptBlock(List<String> attachmentIds);

    /**
     * 按查询词检索附件材料分块（无向量，关键词打分）。
     */
    default List<com.moonligh.caseanalysis.infra.docparse.MaterialChunk> retrieveChunks(
            String attachmentId, String query, Integer topK) {
        return List.of();
    }

    /** 列出附件结构元素（默认 TABLE / FORM_RECEIPT）。 */
    default List<com.moonligh.caseanalysis.infra.docparse.PageElement> listElements(String attachmentId) {
        return List.of();
    }

    /** 按 elementId 取单个结构元素。 */
    default com.moonligh.caseanalysis.infra.docparse.PageElement getElement(String attachmentId, String elementId) {
        return null;
    }
}
