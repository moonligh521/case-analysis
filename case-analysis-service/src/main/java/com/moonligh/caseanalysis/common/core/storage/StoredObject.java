package com.moonligh.caseanalysis.common.core.storage;

public record StoredObject(String objectKey, String bucket, long sizeBytes, String contentType) {}
