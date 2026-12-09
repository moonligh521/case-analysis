package com.moonligh.caseanalysis.domain.citation;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 法条引用核验结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CitationCheckResult {

    /** 是否全部通过（或无引用） */
    private boolean passed;

    /** 是否对正文做过净化 */
    private boolean contentPurified;

    /** 净化后正文（未净化则与原文相同） */
    private String content;

    @Builder.Default
    private List<CitationItem> items = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CitationItem {
        /** 原文引用片段 */
        private String citation;
        /** 法规名 */
        private String lawName;
        /** 条号（规范化展示） */
        private String articleNo;
        private boolean valid;
        /** 未通过原因 */
        private String reason;
    }
}
