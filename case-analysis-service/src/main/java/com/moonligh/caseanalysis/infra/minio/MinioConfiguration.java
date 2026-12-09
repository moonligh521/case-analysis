package com.moonligh.caseanalysis.infra.minio;

import com.moonligh.caseanalysis.common.core.storage.ObjectStoragePort;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * MinIO 客户端配置：与 snail-ai 共用同一套 endpoint / bucket。
 */
@Log4j2
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(MinioProperties.class)
public class MinioConfiguration {

    // MinIO 配置
    private final MinioProperties minioProperties;

    /**
     * 注册 MinIO 客户端 Bean。
     */
    @Bean
    public MinioClient minioClient() {
        // 校验地址
        if (!StringUtils.hasText(minioProperties.getEndpoint())) {
            throw new IllegalStateException("未配置 legal-ai.minio.endpoint");
        }
        // 构建客户端
        MinioClient client = MinioClient.builder()
                .endpoint(minioProperties.getEndpoint())
                .credentials(minioProperties.getAccessKey(), minioProperties.getSecretKey())
                .build();
        // 打就绪日志
        log.info("MinIO 客户端已就绪，endpoint={}, bucket={}",
                minioProperties.getEndpoint(), minioProperties.getBucket());
        return client;
    }

    @Bean
    public ObjectStoragePort objectStoragePort(MinioClient minioClient) {
        return new MinioObjectStorageAdapter(minioClient, minioProperties);
    }

    /**
     * 判断存储桶是否存在（不自动创建，避免误写生产环境）。
     *
     * @param client MinIO 客户端
     * @param bucket 桶名
     * @return 是否存在
     */
    public static boolean bucketExists(MinioClient client, String bucket) throws Exception {
        // 调用 MinIO 探测桶
        return client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
    }
}
