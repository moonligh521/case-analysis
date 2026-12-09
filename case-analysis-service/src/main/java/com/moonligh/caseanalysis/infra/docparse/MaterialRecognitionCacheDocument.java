package com.moonligh.caseanalysis.infra.docparse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 材料识别结果缓存（按 contentHash + 管线指纹）。
 * <p>{@code updatedAt} 上有固定 TTL 索引（默认 30 天，见 {@code recognize-cache-ttl-days}）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaterialRecognitionCacheDocument {

    private String id;
    private String contentHash;
    private String pipelineVersion;
    private RecognizeJobStatus status;
    private String fileName;
    private int pageTotal;
    private int pageSuccess;
    private List<Integer> unreadablePages;
    private List<String> warnings;
    private String digest;
    private boolean digestTruncated;
    private int digestCharCount;
    private String digestStrategy;
    private int digestPriorityPageCount;
    private int digestIndexPageCount;
    private String textForLegacy;
    private Map<Integer, String> pagePreviewUrls;
    private String sourceFormat;
    private String continuousText;
    private Integer stitchJoins;
    private Integer stitchHeadersStripped;
    private List<OcrTextBlock> blocks;
    private List<OcrConflict> conflicts;
    private String schemaVersion;
    private List<LegalFieldCandidate> legalFields;
    /** 轻量页摘要（不含 previewPng） */
    private List<CachedPage> pages;
    private Instant updatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CachedPage {
        private int pageNo;
        private PageRoute route;
        private PageRecognizeStatus status;
        private String nativeText;
        private String ocrText;
        private String mergedText;
        private String nativeQuality;
        private String failReason;
        private String userHint;
        private String previewUrl;
        private String ocrModel;
        private PageLayoutKind layoutKind;
        private Double layoutConfidence;
        private RecognizeStrategy recognizeStrategy;
        private Boolean fallbackUsed;
        private PageQualityProfile qualityProfile;
        private List<OcrTextBlock> blocks;
        private Double ocrConfidence;
        private String ocrEngine;
        private String ocrModelVersion;
        private List<AppliedTransform> preprocessingTransforms;
        private List<String> routeReasons;
        private String secondaryOcrText;
        private String secondaryOcrEngine;
        private String secondaryOcrModel;
        private List<OcrTextBlock> secondaryBlocks;
    }
}
