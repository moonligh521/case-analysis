package com.moonligh.caseanalysis.material;

import java.time.Instant;

/** 已落对象存储的附件引用。 */
public record AttachmentRef(
        String attachmentId,
        String fileName,
        String mediaType,
        long sizeBytes,
        String sha256,
        String objectKey,
        String uploader,
        String tenantId,
        Instant createdAt) {}
