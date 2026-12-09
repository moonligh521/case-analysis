package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import lombok.Builder;
import lombok.Value;

/**
 * 本地/识别文本抽取结果。
 */
@Value
@Builder
public class ExtractResult {

    AttachmentExtractStatusEnum status;
    String text;
    String message;
    /** 结构化识别结果（PDF/图片按页识别时有值） */
    RecognitionResult recognition;

    public static ExtractResult ok(String text) {
        return ExtractResult.builder()
                .status(AttachmentExtractStatusEnum.OK)
                .text(text == null ? "" : text.trim())
                .build();
    }

    public static ExtractResult ok(String text, String message, RecognitionResult recognition) {
        return ExtractResult.builder()
                .status(AttachmentExtractStatusEnum.OK)
                .text(text == null ? "" : text.trim())
                .message(message)
                .recognition(recognition)
                .build();
    }

    public static ExtractResult ocrPending(String message) {
        return ExtractResult.builder()
                .status(AttachmentExtractStatusEnum.OCR_PENDING)
                .text("")
                .message(message)
                .build();
    }

    public static ExtractResult failed(String message) {
        return ExtractResult.builder()
                .status(AttachmentExtractStatusEnum.FAILED)
                .text("")
                .message(message)
                .build();
    }

    public static ExtractResult failed(String message, RecognitionResult recognition) {
        return ExtractResult.builder()
                .status(AttachmentExtractStatusEnum.FAILED)
                .text("")
                .message(message)
                .recognition(recognition)
                .build();
    }
}
