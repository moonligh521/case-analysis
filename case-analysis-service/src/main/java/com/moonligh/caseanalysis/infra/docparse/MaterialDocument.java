package com.moonligh.caseanalysis.infra.docparse;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 轻量材料资产：以 contentHash 为身份，跨附件会话复用入口。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaterialDocument {

    /** = contentHash */
    private String materialId;

    private String contentHash;
    private String fileName;
    private String sourceFormat;
    private String latestAttachmentId;
    private Instant updatedAt;
}
