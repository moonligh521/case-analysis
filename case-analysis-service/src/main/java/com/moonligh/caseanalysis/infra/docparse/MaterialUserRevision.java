package com.moonligh.caseanalysis.infra.docparse;

import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Value;

/** 用户确认稿；sourcePipelineVersion 保存确认时的 artifactRevision，用于阻止旧稿跨 OCR revision 生效。 */
@Value @Builder
public class MaterialUserRevision {
    String revisionId;
    String attachmentId;
    int revisionNo;
    String confirmedText;
    String reviewerId;
    String sourcePipelineVersion;
    boolean current;
    LocalDateTime createdAt;
}
