package com.moonligh.caseanalysis.domain.document.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 附件文本提取状态。
 */
@Getter
@RequiredArgsConstructor
public enum AttachmentExtractStatusEnum {

    /** 已抽出可用正文 */
    OK(1),
    /** 需 OCR（图片/扫描 PDF）；本期未装 Tesseract */
    OCR_PENDING(2),
    /** 解析失败或不支持格式 */
    FAILED(3);

    private final int code;

    public static AttachmentExtractStatusEnum fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (AttachmentExtractStatusEnum e : values()) {
            if (e.code == code) {
                return e;
            }
        }
        return null;
    }
}
