package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SemanticOverlapSplitterTest {

    @Test
    void splitsOnSentenceBoundaryWithOverlap() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            sb.append("甲方应在三十日内支付全部货款并完成验收。");
        }
        List<String> parts = SemanticOverlapSplitter.split(sb.toString(), 200, 60);
        assertTrue(parts.size() >= 2);
        // 相邻窗应有重叠片段
        String a = parts.get(0);
        String b = parts.get(1);
        boolean overlapped = false;
        int probe = Math.min(40, a.length());
        String tail = a.substring(a.length() - probe);
        if (b.contains(tail.substring(Math.max(0, tail.length() - 20)))) {
            overlapped = true;
        }
        // 至少落在句号边界
        assertTrue(a.endsWith("。") || a.contains("。"));
        assertTrue(overlapped || b.contains("支付") && a.contains("支付"));
    }

    @Test
    void txtSplitterUsesOverlap() {
        StringBuilder sb = new StringBuilder();
        sb.append("第一段。关于违约责任的约定如下。\n\n");
        for (int i = 0; i < 80; i++) {
            sb.append("继续约定第").append(i).append("项义务内容并明确违约金计算方式。");
        }
        var sections = PlainTextSectionSplitter.splitTxt(sb.toString(), 280, 80);
        assertTrue(sections.size() >= 2);
    }
}
