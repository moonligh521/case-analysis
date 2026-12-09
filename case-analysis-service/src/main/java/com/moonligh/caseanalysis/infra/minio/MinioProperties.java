package com.moonligh.caseanalysis.infra.minio;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MinIO 配置属性，对齐 snail-ai 的 snail-ai.resource.minio。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.minio")
public class MinioProperties {

    /** 服务地址，例如 http://host:9000 */
    private String endpoint;

    /** 访问密钥 Access Key */
    private String accessKey;

    /** 秘密密钥 Secret Key */
    private String secretKey;

    /** 默认存储桶名称 */
    private String bucket = "snail-ai";

    /** 成稿对象前缀，如 legal-exports */
    private String exportObjectPrefix = "legal-exports";

    /** 用户附件对象前缀 */
    private String attachmentObjectPrefix = "legal-attachments";

    /** Word 预签名下载有效期（秒），默认 7 天 */
    private long presignExpireSeconds = 604800L;
}
