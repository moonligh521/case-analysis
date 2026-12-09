package com.moonligh.caseanalysis.common.core.storage;

import java.io.InputStream;
import java.time.Duration;

/**
 * 对象存储 SPI。common-core 不依赖 MinIO；具体适配器留在应用模块。
 */
public interface ObjectStoragePort {

    StoredObject put(PutObjectCommand command);

    InputStream get(String objectKey);

    String presignDownload(String objectKey, Duration ttl);
}
