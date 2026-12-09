package com.moonligh.caseanalysis.common.core.storage;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.io.InputStream;
import java.util.Map;

public record PutObjectCommand(
        String objectKey,
        InputStream content,
        long sizeBytes,
        String contentType,
        Map<String, String> headers) {

    public PutObjectCommand {
        if (objectKey == null || objectKey.isBlank()) {
            throw new LegalAiException("INPUT_INVALID", "objectKey required");
        }
        if (content == null) {
            throw new LegalAiException("INPUT_INVALID", "content required");
        }
        headers = headers == null || headers.isEmpty() ? Map.of() : Map.copyOf(headers);
    }

    public static PutObjectCommand of(String objectKey, InputStream content, long sizeBytes, String contentType) {
        return new PutObjectCommand(objectKey, content, sizeBytes, contentType, Map.of());
    }
}
