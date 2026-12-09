package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import java.util.List;
import lombok.Builder;
import lombok.Value;

/** 引擎原始结果。引擎不提供坐标时 blocks 为空，不伪造 bbox。 */
@Value
@Builder(toBuilder = true)
public class PageOcrResult {
    String engine;
    String model;
    String modelVersion;
    OcrRunStatus status;
    String rawText;
    String markdown;
    List<OcrTextBlock> blocks;
    Double engineConfidence;
    long elapsedMs;
    String requestId;
    List<String> warnings;
}
