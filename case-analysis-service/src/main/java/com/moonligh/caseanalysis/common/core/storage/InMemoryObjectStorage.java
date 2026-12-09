package com.moonligh.caseanalysis.common.core.storage;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/** 进程内对象存储，供契约测试与本地假实现使用。 */
public final class InMemoryObjectStorage implements ObjectStoragePort {

    private final String bucket;
    private final ConcurrentHashMap<String, byte[]> objects = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> contentTypes = new ConcurrentHashMap<>();

    public InMemoryObjectStorage(String bucket) {
        this.bucket = bucket == null || bucket.isBlank() ? "memory" : bucket;
    }

    @Override
    public StoredObject put(PutObjectCommand command) {
        try {
            byte[] bytes = command.content().readAllBytes();
            objects.put(command.objectKey(), bytes);
            contentTypes.put(command.objectKey(), command.contentType());
            return new StoredObject(command.objectKey(), bucket, bytes.length, command.contentType());
        } catch (LegalAiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new LegalAiException("STORAGE_FAILED", "put failed", ex);
        }
    }

    @Override
    public InputStream get(String objectKey) {
        byte[] bytes = objects.get(objectKey);
        if (bytes == null) {
            throw new LegalAiException("OBJECT_NOT_FOUND", "object not found: " + objectKey);
        }
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public String presignDownload(String objectKey, Duration ttl) {
        if (!objects.containsKey(objectKey)) {
            throw new LegalAiException("OBJECT_NOT_FOUND", "object not found: " + objectKey);
        }
        long seconds = ttl == null ? 0 : Math.max(1, ttl.toSeconds());
        return "memory://" + bucket + "/" + objectKey + "?ttl=" + seconds;
    }
}
