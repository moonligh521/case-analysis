package com.moonligh.caseanalysis.domain.document.res;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 附件上传与解析结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachmentUploadRes {

    private String attachmentId;
    private String fileName;
    private String contentType;
    private Integer extractStatus;
    /** 证据路径：识别全文（非润色）；起草路径可能为问题润色稿 */
    private String polishedText;
    /** 优先级摘要速览（非主正文；主正文见 polishedText） */
    private String digest;
    private Boolean truncated;
    private String message;
    private Integer pageTotal;
    private List<Integer> unreadablePages;
    private String organizedText;
    /** SKIPPED | OK | FAILED | PARTIAL | PENDING */
    private String organizeStatus;
    private String digestStrategy;
    private Integer digestPriorityPageCount;
    private Integer digestIndexPageCount;
    /** SINGLE | BATCH */
    private String organizeMode;
    private Integer organizeChunkCount;
    /** 识别已完成页数（异步 OCR 进度） */
    private Integer recognizeDonePages;
    /** 识别总页数（异步 OCR 进度） */
    private Integer recognizeTotalPages;
    /** 异常页预览：pageNo → URL */
    private java.util.Map<Integer, String> pagePreviewUrls;
    /** 即将进入 Sync 的附件包预览（只读） */
    private AttachmentSyncPack syncPackPreview;
    /** 本次 OCR 墙钟耗时（毫秒） */
    private Long ocrElapsedMs;
    /** 是否命中识别缓存 */
    private Boolean ocrCacheHit;
    /** 关键信息卡是否按相同确认稿和当前提取版本复用；与 OCR 缓存独立。 */
    private Boolean materialCardCacheHit;
    private String organizeVersion;
    /** P01/P02：解析状态，不等于文件已确认或事实已证明。 */
    private String parseStatus;
    private PageSummary pageSummary;
    private Double qualityScore;
    private java.util.List<com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate> fieldCandidates;
    private java.util.List<com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService.ReviewTaskView> reviewTasks;
    /** 流程许可，质量风险不得置 false。 */
    private Boolean canContinue;
    private String analysisReadiness;
    private com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService.QualityScores quality;
    private String riskSummary;
    private String fileConfirmStatus;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PageSummary {
        private Integer total;
        private Integer readable;
        private Integer lowQuality;
        private Integer unreadable;
        private Integer duplicate;
    }
}
