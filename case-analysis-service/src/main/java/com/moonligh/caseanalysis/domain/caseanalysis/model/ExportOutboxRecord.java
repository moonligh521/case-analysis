package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import lombok.Data;

/** 会话 JSON 中持久化的导出 Outbox；失败不会丢失，下一次请求可幂等重试。 */
@Data
public class ExportOutboxRecord {
    private String exportId;
    /** PENDING | PROCESSING | SUCCEEDED | RETRY_PENDING | FAILED */
    private String status;
    private int attempts;
    private String resultVersion;
    private String fileName;
    private String storageKey;
    private String downloadUrl;
    private Long expireSeconds;
    private String lastError;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime nextRetryAt;
}
