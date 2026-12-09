package com.moonligh.caseanalysis.material;

import java.io.InputStream;

/**
 * 完成上传。{@code existingObjectKey} 非空时采用已有对象，不再二次写入。
 */
public record UploadCompleteCommand(
        InputStream content,
        long sizeBytes,
        String contentType,
        String sha256,
        String existingObjectKey) {

    public static UploadCompleteCommand of(InputStream content, long sizeBytes, String contentType, String sha256) {
        return new UploadCompleteCommand(content, sizeBytes, contentType, sha256, null);
    }

    public static UploadCompleteCommand existing(String objectKey, long sizeBytes, String contentType, String sha256) {
        return new UploadCompleteCommand(null, sizeBytes, contentType, sha256, objectKey);
    }
}
