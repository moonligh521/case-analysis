package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.AttachmentMetaStore;

/** Projects durable shard aggregate state onto the durable attachment row. */
final class OcrAttachmentStatusPersistence {
    private final AttachmentMetaStore metaStore;

    OcrAttachmentStatusPersistence(AttachmentMetaStore metaStore) {
        this.metaStore = metaStore;
    }

    AttachmentRecord persist(String attachmentId, String aggregateStatus, int pageTotal) {
        AttachmentExtractStatusEnum status;
        String message;
        Integer donePages = null;
        if ("SUCCEEDED".equals(aggregateStatus)) {
            status = AttachmentExtractStatusEnum.OK;
            message = "OCR 页段识别完成，等待材料合并";
            donePages = pageTotal;
        } else if ("FAILED".equals(aggregateStatus)) {
            status = AttachmentExtractStatusEnum.FAILED;
            message = "OCR 页段存在失败，可恢复重试";
        } else {
            status = AttachmentExtractStatusEnum.OCR_PENDING;
            message = "OCR 页段仍在排队或执行";
        }
        metaStore.updateOcrStatus(attachmentId, status, message, donePages, pageTotal);
        return metaStore.findMeta(attachmentId).orElse(null);
    }
}
