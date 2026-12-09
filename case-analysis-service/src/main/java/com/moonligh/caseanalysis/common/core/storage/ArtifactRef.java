package com.moonligh.caseanalysis.common.core.storage;

/**
 * 存储层工件坐标。业务附件生命周期由 material 模块拥有。
 */
public record ArtifactRef(
        String attachmentId,
        String objectKey,
        String bucket,
        String contentType,
        long sizeBytes,
        String checksum) {}
