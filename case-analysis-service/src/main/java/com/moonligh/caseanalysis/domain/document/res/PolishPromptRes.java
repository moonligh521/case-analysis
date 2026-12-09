package com.moonligh.caseanalysis.domain.document.res;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 问题润色响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PolishPromptRes {

    /** 润色后的正文（可直接写回输入框）。 */
    private String polishedText;
}
