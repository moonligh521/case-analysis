package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.infra.docparse.PageLayoutKind;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptContext.Batch;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class OcrRequest {
    String attachmentId;
    int pageNo;
    byte[] image;
    String mimeType;
    PageLayoutKind expectedLayout;
    OcrPromptStrategy promptStrategy;
    String modelOverride;
    boolean needCoordinates;
    boolean needTableStructure;
    boolean needSealRecognition;
    boolean needCharacterConfidence;
    /** OCR 批次在提交页任务前冻结的提示词快照集合。 */
    Batch promptBatch;
}
