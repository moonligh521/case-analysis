package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;

/**
 * 单页识别结果。
 */
@Value
@Builder(toBuilder = true)
public class RecognizedPage {
    int pageNo;
    PageRoute route;
    PageRecognizeStatus status;
    String nativeText;
    String ocrText;
    String mergedText;
    String nativeQuality;
    String failReason;
    String userHint;
    /** 渲染预览 PNG（UNREADABLE/IMAGE 时可能有；上传对象存储前仅内存） */
    byte[] previewPng;
    /** 页预览可访问 URL（MinIO 预签名，可选） */
    String previewUrl;
    String ocrModel;
    PageLayoutKind layoutKind;
    Double layoutConfidence;
    List<PageRegion> regions;
    RecognizeStrategy recognizeStrategy;
    Boolean fallbackUsed;
    /** OCR V2：页质量与行/块级可追溯结果；旧引擎可暂为空。 */
    PageQualityProfile qualityProfile;
    List<OcrTextBlock> blocks;
    /** 引擎级平均置信度，不等同于最终正确率。 */
    Double ocrConfidence;
    String ocrEngine;
    String ocrModelVersion;
    /** 已应用的预处理步骤；原图始终保留在 previewPng/MinIO。 */
    List<AppliedTransform> preprocessingTransforms;
    List<String> routeReasons;
    /** 高风险页按需二读的原始结果，只供对比，不覆盖主 OCR。 */
    String secondaryOcrText;
    String secondaryOcrEngine;
    String secondaryOcrModel;
    List<OcrTextBlock> secondaryBlocks;
}
