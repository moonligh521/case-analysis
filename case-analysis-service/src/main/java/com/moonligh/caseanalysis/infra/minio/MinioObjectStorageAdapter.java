package com.moonligh.caseanalysis.infra.minio;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.common.core.storage.ObjectStoragePort;
import com.moonligh.caseanalysis.common.core.storage.PutObjectCommand;
import com.moonligh.caseanalysis.common.core.storage.StoredObject;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;
import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * MinIO 适配器。具体客户端留在 service，直到后续模块再迁移。
 */
public class MinioObjectStorageAdapter implements ObjectStoragePort {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;

    public MinioObjectStorageAdapter(MinioClient minioClient, MinioProperties minioProperties) {
        this.minioClient = minioClient;
        this.minioProperties = minioProperties;
    }

    @Override
    public StoredObject put(PutObjectCommand command) {
        try {
            PutObjectArgs.Builder builder = PutObjectArgs.builder()
                    .bucket(minioProperties.getBucket())
                    .object(command.objectKey())
                    .stream(command.content(), command.sizeBytes(), -1)
                    .contentType(command.contentType());
            if (!command.headers().isEmpty()) {
                builder.headers(command.headers());
            }
            minioClient.putObject(builder.build());
            return new StoredObject(
                    command.objectKey(), minioProperties.getBucket(), command.sizeBytes(), command.contentType());
        } catch (Exception ex) {
            throw wrap("STORAGE_FAILED", "put failed: " + command.objectKey(), ex);
        }
    }

    @Override
    public InputStream get(String objectKey) {
        try {
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(minioProperties.getBucket())
                    .object(objectKey)
                    .build());
        } catch (Exception ex) {
            throw wrap(notFound(ex) ? "OBJECT_NOT_FOUND" : "STORAGE_FAILED", "get failed: " + objectKey, ex);
        }
    }

    @Override
    public String presignDownload(String objectKey, Duration ttl) {
        long seconds = ttl == null ? 60L : Math.max(1L, ttl.toSeconds());
        try {
            return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(minioProperties.getBucket())
                    .object(objectKey)
                    .expiry((int) Math.min(seconds, Integer.MAX_VALUE), TimeUnit.SECONDS)
                    .build());
        } catch (Exception ex) {
            throw wrap("STORAGE_FAILED", "presign failed: " + objectKey, ex);
        }
    }

    private static boolean notFound(Exception ex) {
        if (ex instanceof ErrorResponseException error && error.errorResponse() != null) {
            return "NoSuchKey".equals(error.errorResponse().code());
        }
        return false;
    }

    private static LegalAiException wrap(String code, String message, Exception ex) {
        if (ex instanceof LegalAiException legal) {
            return legal;
        }
        return new LegalAiException(code, message, ex);
    }
}
