package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AttachmentRecord {

    private String attachmentId;
    private String fileName;
    private String contentType;
    private String storageKey;
    private AttachmentExtractStatusEnum extractStatus;
    private String polishedText;
    private String message;
    private String organizedText;
    /** 不可截断的材料事实包 JSON；organizedText 仅作展示与模型辅助文本。 */
    private String factPackJson;
    private String organizeStatus;
    private String organizeMode;
    private Integer organizeChunkCount;
    private String digestStrategy;
    private Integer digestPriorityPageCount;
    private Integer digestIndexPageCount;
    /** 异步整理用（内存） */
    private RecognitionResult recognition;
    /** 异步识别进度 */
    private Integer recognizeDonePages;
    private Integer recognizeTotalPages;
    private java.util.Map<Integer, String> pagePreviewUrls;
    /** 文件内容 sha256；用于 MySQL 识别缓存回填（P1 SoT） */
    private String contentHash;
    /** 人工最新确认稿；下游优先消费，不反写 OCR 原文。 */
    private String userConfirmedText;
    private Integer userRevisionNo;
    /** 确认稿哈希 + 材料 Prompt/提取器版本；仅约束 organizedText，绝不影响 OCR 识别缓存。 */
    private String organizeInputHash;
    private String organizeVersion;
    private Boolean materialCardCacheHit;
}
