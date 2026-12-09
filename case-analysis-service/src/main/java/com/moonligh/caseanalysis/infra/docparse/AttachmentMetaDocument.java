package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import java.time.Instant;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 附件会话元数据（多实例共享，不含完整 RecognitionResult）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachmentMetaDocument {

    private String attachmentId;

    private String fileName;
    private String contentType;
    private String storageKey;
    private String contentHash;
    private AttachmentExtractStatusEnum extractStatus;
    private String polishedText;
    private String message;
    private String organizedText;
    private String organizeStatus;
    private String organizeMode;
    private Integer organizeChunkCount;
    private String digestStrategy;
    private Integer digestPriorityPageCount;
    private Integer digestIndexPageCount;
    private Integer recognizeDonePages;
    private Integer recognizeTotalPages;
    private Map<Integer, String> pagePreviewUrls;
    private Instant updatedAt;
}
