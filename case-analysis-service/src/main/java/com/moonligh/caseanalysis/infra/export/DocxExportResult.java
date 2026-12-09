package com.moonligh.caseanalysis.infra.export;

/**
 * Word 导出并上传后的结果；异步 Outbox 时可先返回 EXPORT_PENDING。
 */
public record DocxExportResult(
        String storageKey,
        String fileName,
        String downloadUrl,
        Long expireSeconds,
        String status,
        String exportId) {

    public DocxExportResult(String storageKey, String fileName, String downloadUrl, Long expireSeconds) {
        this(storageKey, fileName, downloadUrl, expireSeconds, "SUCCEEDED", null);
    }

    public static DocxExportResult pending(String exportId, String fileName) {
        return new DocxExportResult(null, fileName, null, null, "EXPORT_PENDING", exportId);
    }
}
