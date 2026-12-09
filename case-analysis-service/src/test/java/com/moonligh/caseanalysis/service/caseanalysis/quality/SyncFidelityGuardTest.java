package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SyncFidelityGuardTest {

    private final SyncFidelityGuard guard = new SyncFidelityGuard();

    @Test
    void unknownFileNameIsDowngraded() {
        String summary = "材料记载显示验收单.pdf载明终验合格。";
        String out = guard.sanitizeSummary(summary, List.of("采购合同.pdf", "验收单-甲方.pdf"));
        assertTrue(out.contains("AI推断") || out.contains("未见上传附件"));
        assertFalse(out.contains("验收单.pdf载明"));
    }

    @Test
    void knownFileNameKept() {
        String summary = "材料记载：采购合同.pdf约定总价。";
        String out = guard.sanitizeSummary(summary, List.of("采购合同.pdf"));
        assertTrue(out.contains("采购合同.pdf"));
    }
}
