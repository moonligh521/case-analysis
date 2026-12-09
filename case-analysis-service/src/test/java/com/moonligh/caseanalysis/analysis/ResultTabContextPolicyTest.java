package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultTabContextPolicyTest {

    @Test
    void p08KeepsEveryPaymentPhaseAndDropsOcrBody() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("paymentPlan", "3.1:30%;3.2:30%;3.3:30%;3.4:10%");
        fields.put("disputes", "货款是否到期");
        fields.put("ocrBody", "OCR原文".repeat(800));
        CompiledTabContext compiled = ResultTabContextCatalog.of("P08").compile(new TabContextInput("fact-v1", fields));

        assertTrue(compiled.payload().contains("3.1"));
        assertTrue(compiled.payload().contains("3.2"));
        assertTrue(compiled.payload().contains("3.3"));
        assertTrue(compiled.payload().contains("3.4"));
        assertFalse(compiled.payload().contains("OCR原文"));
        assertTrue(compiled.manifest().trimActions().contains("DROP_OCR_BODY"));
        assertFalse(compiled.manifest().trimActions().stream().anyMatch(a -> a.contains("DROP_PAYMENT")));
        assertTrue(compiled.manifest().finalChars() <= ContextManifest.TAB_BUDGET_CHARS);
        ContextManifest validated = ResultTabContextCatalog.of("P08").validate(compiled);
        assertEquals(compiled.manifest().finalChars(), validated.finalChars());
    }

    @Test
    void oversizedUncroppablePaymentPlanIsShardedNotDeleted() {
        StringBuilder phases = new StringBuilder();
        for (int i = 1; i <= 320; i++) {
            phases.append("P-").append(i).append(':')
                    .append("第").append(i).append("期付款条件：验收、开票及付款申请资料齐备后支付。");
        }
        Map<String, String> fields = Map.of("paymentPlan", phases.toString(), "disputes", "价款");
        CompiledTabContext compiled = ResultTabContextCatalog.of("P08").compile(new TabContextInput("fact-v2", fields));

        assertTrue(compiled.manifest().sharded());
        assertTrue(compiled.manifest().trimActions().contains("SHARD_PAYMENT_PLAN"));
        assertFalse(compiled.manifest().trimActions().stream().anyMatch(a -> a.startsWith("DROP_PAYMENT")));
        for (int i = 1; i <= 320; i++) {
            assertTrue(compiled.payload().contains("P-" + i), "missing phase P-" + i);
        }
        assertTrue(compiled.manifest().finalChars() <= ContextManifest.TAB_BUDGET_CHARS);
        assertFalse(compiled.shardKeys().isEmpty());
    }

    @Test
    void p06ForbidsFullLedgerAndOcr() {
        Map<String, String> fields = Map.of(
                "disputes", "履行抗辩",
                "keyFacts", "合同3.1已到期",
                "attachmentLedger", "完整附件台账".repeat(20),
                "ocrBody", "OCR原文");
        CompiledTabContext compiled = ResultTabContextCatalog.of("P06").compile(new TabContextInput("fact-v1", fields));
        assertFalse(compiled.payload().contains("完整附件台账"));
        assertFalse(compiled.payload().contains("OCR原文"));
        assertTrue(compiled.payload().contains("履行抗辩"));
    }

    @Test
    void validateFailsClosedWhenPayloadExceedsBudgetWithoutShard() {
        CompiledTabContext oversized = new CompiledTabContext(
                "P10",
                "x".repeat(ContextManifest.TAB_BUDGET_CHARS + 1),
                new ContextManifest("fact-v1", Map.of(), java.util.List.of(), ContextManifest.TAB_BUDGET_CHARS + 1, false),
                java.util.List.of());
        IllegalStateException ex = assertThrows(
                IllegalStateException.class, () -> ResultTabContextCatalog.of("P10").validate(oversized));
        assertTrue(ex.getMessage().contains("CONTEXT_BUDGET_EXCEEDED"));
    }
}
