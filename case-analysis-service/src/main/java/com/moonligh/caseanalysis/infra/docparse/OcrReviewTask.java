package com.moonligh.caseanalysis.infra.docparse;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class OcrReviewTask {
    private String taskId;
    private String attachmentId;
    private int pageNo;
    private String fieldId;
    private LegalFieldType fieldType;
    private String reason;
    private String priority;
    private OcrReviewStatus status;
    private String sourceText;
    private String suggestedValue;
    private String confirmedValue;
    private BoundingBox bbox;
    private String blockId;
    private String reviewerId;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
