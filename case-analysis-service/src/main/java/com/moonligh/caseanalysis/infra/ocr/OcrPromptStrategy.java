package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;

/** OCR Prompt 策略（对应版面成分）。 */
public enum OcrPromptStrategy {
    DEFAULT,
    TABLE,
    CHAT,
    FORM,
    PHOTO,
    /** 混排整页 / 分区回退 */
    MIXED;

    /** 对应 {@code WF_MATERIAL} alias。 */
    public String aliasCode() {
        return switch (this) {
            case TABLE -> CaseAnalysisPromptNodes.OCR_TABLE;
            case CHAT -> CaseAnalysisPromptNodes.OCR_CHAT;
            case FORM -> CaseAnalysisPromptNodes.OCR_FORM;
            case PHOTO -> CaseAnalysisPromptNodes.OCR_PHOTO;
            case MIXED -> CaseAnalysisPromptNodes.OCR_MIXED;
            default -> CaseAnalysisPromptNodes.OCR_DEFAULT;
        };
    }
}
