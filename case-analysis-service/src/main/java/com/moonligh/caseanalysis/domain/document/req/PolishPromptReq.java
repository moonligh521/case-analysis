package com.moonligh.caseanalysis.domain.document.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 问题润色请求：对起草输入框原文做表述整理。
 */
@Data
public class PolishPromptReq {

    /**
     * 用户原始输入（trim 后非空）。
     * 上限与附件单文件摘录上限对齐，便于 OCR 后润色与手动再次润色。
     */
    @NotBlank(message = "text 不能为空")
    @Size(max = 32000, message = "text 最长 32000 字符")
    private String text;
}
