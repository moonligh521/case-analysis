package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;

/**
 * 材料识别结果（文书/案情共用契约）。
 */
@Value
@Builder(toBuilder = true)
public class RecognitionResult {
    String fileName;
    String contentHash;
    RecognizeJobStatus status;
    int pageTotal;
    int pageSuccess;
    List<Integer> unreadablePages;
    List<String> warnings;
    List<RecognizedPage> pages;
    /** 进业务 Prompt 的预算内摘要 */
    String digest;
    boolean digestTruncated;
    int digestCharCount;
    /** PRIORITY_V1 | SEQUENTIAL */
    String digestStrategy;
    int digestPriorityPageCount;
    int digestIndexPageCount;
    /** 兼容旧链路：拼好的全文视图（仍受 digest 预算约束，等于 digest） */
    String textForLegacy;
    /** 异常页预览 URL：pageNo → 预签名链接 */
    Map<Integer, String> pagePreviewUrls;
    /** PDF|IMAGE|DOCX|XLSX|XLS|TXT|MD */
    String sourceFormat;
    /** E2：跨页/跨节缝合后的连续正文（默认可不进 Agent） */
    String continuousText;
    Integer stitchJoins;
    Integer stitchHeadersStripped;
    /** E3：检索分块 */
    List<MaterialChunk> chunks;
    /** E4：表/图等结构元素 */
    List<PageElement> elements;
    /** OCR V2：跨页统一块索引与冲突；兼容期允许为空。 */
    List<OcrTextBlock> blocks;
    List<OcrConflict> conflicts;
    @Builder.Default
    String schemaVersion = "2.0";
    String pipelineVersion;
    List<LegalFieldCandidate> legalFields;
    /** 本次识别墙钟耗时（含并行页等待；缓存命中则为回填耗时） */
    Long ocrElapsedMs;
    Boolean ocrCacheHit;
}
