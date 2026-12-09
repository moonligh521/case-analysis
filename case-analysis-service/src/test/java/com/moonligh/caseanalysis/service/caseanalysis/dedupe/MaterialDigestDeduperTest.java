package com.moonligh.caseanalysis.service.caseanalysis.dedupe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * MaterialDigestDeduper 单测：精确 hash 去重、近重复保留更长、冲突金额双留。
 */
class MaterialDigestDeduperTest {

    /** 被测去重器，无 Spring 容器依赖。 */
    private final MaterialDigestDeduper deduper = new MaterialDigestDeduper();

    @Test
    void dropsExactDuplicateDigests() {
        /** 规范化后完全相同的 digest 只保留第一条。 */
        List<String> in = List.of("合同总价1452803元", "合同总价1452803元");
        List<String> out = deduper.dedupeDigests(in);
        assertEquals(1, out.size());
        assertEquals(1, deduper.getLastDroppedCount());
    }

    @Test
    void treatsWhitespaceAndFullwidthAsExactDuplicate() {
        /** 空白与全角数字差异应视为同一 hash 键。 */
        List<String> in = List.of("总价1452803元", "  总价１４５２８０３元  ");
        List<String> out = deduper.dedupeDigests(in);
        assertEquals(1, out.size());
    }

    @Test
    void treatsAmountCommaVariantsAsExactDuplicate() {
        /** 千分位逗号统一后应视为精确重复。 */
        List<String> in = List.of("合同总价1,452,803元", "合同总价1452803元");
        List<String> out = deduper.dedupeDigests(in);
        assertEquals(1, out.size());
    }

    @Test
    void keepsLongerNearDuplicateWithSharedPrefix() {
        /** 同指纹前缀且长度比≥0.9 时保留更长的一条。 */
        String shorter = "甲".repeat(90);
        String longer = shorter + "乙".repeat(9);
        assertTrue(
                (double) deduper.fingerprintForTest(shorter).length()
                        / deduper.fingerprintForTest(longer).length()
                        >= 0.9);
        List<MaterialDigestItem> in = List.of(
                new MaterialDigestItem("m1", shorter),
                new MaterialDigestItem("m2", longer));
        List<MaterialDigestItem> out = deduper.dedupeItems(in);
        assertEquals(1, out.size());
        assertEquals("m2", out.get(0).getId());
        assertTrue(out.get(0).getText().length() > shorter.length());
    }

    @Test
    void keepsDistinctDigests() {
        /** 主题不同的 digest 应全部保留。 */
        List<String> in = List.of("原告张三诉被告李四", "工程验收合格日期2022年9月24日");
        List<String> out = deduper.dedupeDigests(in);
        assertEquals(2, out.size());
        assertEquals(0, deduper.getLastDroppedCount());
    }

    @Test
    void keepsConflictingAmountDigests() {
        /** 同主题不同金额不得静默丢弃（与 L2 冲突双留原则一致）。 */
        List<MaterialDigestItem> in = List.of(
                new MaterialDigestItem("a", "合同总价为1452803元"),
                new MaterialDigestItem("b", "合同总价为1500000元"));
        List<MaterialDigestItem> out = deduper.dedupeItems(in);
        assertEquals(2, out.size());
    }

    @Test
    void dedupeItemsPreservesOrderOfSurvivors() {
        /** 去重后相对顺序与输入一致。 */
        List<MaterialDigestItem> in = List.of(
                new MaterialDigestItem("1", "独立摘录A"),
                new MaterialDigestItem("2", "独立摘录B"),
                new MaterialDigestItem("3", "独立摘录A"));
        List<MaterialDigestItem> out = deduper.dedupeItems(in);
        assertEquals(2, out.size());
        assertEquals("1", out.get(0).getId());
        assertEquals("2", out.get(1).getId());
    }

    @Test
    void nullAndBlankInputsAreSkipped() {
        /** 空项过滤，不抛异常。 */
        List<String> in = new ArrayList<>();
        in.add(null);
        in.add("  ");
        in.add("有效digest");
        List<String> out = deduper.dedupeDigests(in);
        assertEquals(1, out.size());
        assertEquals("有效digest", out.get(0));
    }
}
