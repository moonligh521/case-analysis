package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.ContextManifest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultContextAssemblerTest {

    private final ResultContextAssembler assembler = new ResultContextAssembler();

    @Test
    void uncroppableOverflowReturnsNeedsShardingWithoutCallingModel() {
        StringBuilder paymentPlan = new StringBuilder();
        for (int i = 1; i <= 200; i++) {
            paymentPlan
                    .append("3.")
                    .append(i)
                    .append(':')
                    .append("第")
                    .append(i)
                    .append("期付款条件：验收、开票、付款申请及质量整改资料齐备后支付约定比例价款，不得推定条件成就。");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("paymentPlan", paymentPlan.toString());
        fields.put("partyVerifyStatus", "plaintiffs=甲;defendants=乙");
        fields.put("criticalFactSources", "fact-1|fact-2");
        fields.put("verifiedCites", "民法典第509条");
        fields.put("disputes", "货款是否到期");
        fields.put("evidenceAnchors", "fact-1");
        fields.put("ocrBody", "OCR原文".repeat(500));
        fields.put("duplicateFacts", "重复事实".repeat(100));
        fields.put("lowScoreRetrieval", "低分检索".repeat(100));

        ResultInputSnapshot input = new ResultInputSnapshot(
                "rev-1",
                fields,
                List.of("fact-1", "fact-2"),
                List.of("src-1"),
                List.of(),
                List.of(),
                List.of("fact-1", "fact-2"),
                List.of("fact-1"),
                List.of("民法典第509条"),
                List.of(),
                List.of(),
                List.of());

        ResultTabContext ctx =
                assembler.assemble(ResultTab.P08, input, ContextManifest.TAB_BUDGET_CHARS);

        assertEquals(ResultContextStatus.NEEDS_SHARDING, ctx.status());
        assertTrue(ctx.needsSharding());
        assertTrue(ctx.inputChars() > ContextManifest.TAB_BUDGET_CHARS);
        assertTrue(ctx.trimmedRecords().stream().anyMatch(a -> a.startsWith("CROP_") || a.contains("NEEDS_SHARDING")));
        // croppable 已裁；不可裁剪字段仍保留在 payload 中供分片规划
        assertTrue(ctx.payload().contains("paymentPlan="));
        assertTrue(ctx.trimmedRecords().contains("CROP_OCR_BODY")
                || ctx.trimmedRecords().contains("DROP_OCR_BODY"));
    }

    @Test
    void readyWhenUncroppableFitsBudget() {
        Map<String, String> fields = Map.of(
                "paymentPlan", "3.1:30%:到货付款:UNPROVEN",
                "disputes", "价款争议",
                "evidenceAnchors", "f1",
                "ocrBody", "应被丢弃的OCR");
        ResultInputSnapshot input = new ResultInputSnapshot(
                "rev-2",
                fields,
                List.of("f1"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of("f1"),
                List.of(),
                List.of(),
                List.of(),
                List.of());

        ResultTabContext ctx = assembler.assemble(ResultTab.P08, input, ContextManifest.TAB_BUDGET_CHARS);

        assertEquals(ResultContextStatus.READY, ctx.status());
        assertTrue(ctx.payload().contains("3.1"));
        assertTrue(!ctx.payload().contains("应被丢弃的OCR"));
    }
}
