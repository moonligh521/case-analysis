package com.moonligh.caseanalysis.material;

/** 申请上传凭证。对象尚未写入。 */
public record UploadCommand(String fileName, String contentType, long sizeBytes, String sha256) {}
