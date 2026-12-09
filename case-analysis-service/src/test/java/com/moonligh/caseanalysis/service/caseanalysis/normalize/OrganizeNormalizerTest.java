package com.moonligh.caseanalysis.service.caseanalysis.normalize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * OrganizeNormalizer 单测：拆句、去重、编号、冲突双留。
 */
class OrganizeNormalizerTest {

    /** 被测整理器，无 Spring 容器依赖。 */
    private final OrganizeNormalizer normalizer = new OrganizeNormalizer();

    @Test
    void splitsLongFactAndDedupsExactDuplicates() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setCauseOfAction("技术合同纠纷");
        org.setCauseCode("T");
        org.setPlaintiffs(List.of("苏州A公司"));
        org.setDefendants(List.of("合肥B公司"));
        String longFact = "甲".repeat(50) + "。乙".repeat(50) + "。";
        org.setFacts(List.of(longFact, longFact.trim(), "短事实一"));
        org.setClaims(List.of("请求支付余款", "请求支付余款"));

        NormalizedOrganize n = normalizer.normalize(org);

        assertTrue(n.getFactBullets().size() >= 2);
        assertEquals("F01", n.getFactBullets().get(0).getId());
        assertTrue(n.getFactBullets().stream().allMatch(b -> b.getText().length() <= 120));
        assertEquals(1, n.getClaimBullets().size());
        assertEquals("C01", n.getClaimBullets().get(0).getId());
    }

    @Test
    void dropsContainedShorterDuplicate() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of(
                "2022年7月11日双方签订采购合同，总价1452803元",
                "2022年7月11日双方签订采购合同"));
        NormalizedOrganize n = normalizer.normalize(org);
        assertEquals(1, n.getFactBullets().size());
        assertTrue(n.getFactBullets().get(0).getText().contains("1452803"));
    }

    @Test
    void mapsCauseOfActionToCauseNameAndCopiesParties() {
        /** 构造含案由与三方当事人的梳理快照。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setCauseOfAction("技术合同纠纷");
        org.setCauseCode("T");
        org.setCauseFullPath("合同纠纷/技术合同纠纷");
        org.setPlaintiffs(List.of("苏州A公司"));
        org.setDefendants(List.of("合肥B公司"));
        org.setThirdParties(List.of("丙公司"));
        /** 调用整理。 */
        NormalizedOrganize n = normalizer.normalize(org);
        /** 案由名称必须从 causeOfAction 映射，不得丢案由编码与路径。 */
        assertEquals("技术合同纠纷", n.getCauseName());
        assertEquals("T", n.getCauseCode());
        assertEquals("合同纠纷/技术合同纠纷", n.getCauseFullPath());
        assertEquals(List.of("苏州A公司"), n.getPlaintiffs());
        assertEquals(List.of("合肥B公司"), n.getDefendants());
        assertEquals(List.of("丙公司"), n.getThirdParties());
    }

    @Test
    void assignsClaimSideByHeuristic() {
        /** 三条请求分别含被告、第三人、以及默认原告侧。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setClaims(List.of("请求判令被告支付违约金", "第三人应返还设备", "请求确认合同有效"));
        /** 调用整理。 */
        NormalizedOrganize n = normalizer.normalize(org);
        /** 编号连续。 */
        assertEquals(3, n.getClaimBullets().size());
        assertEquals("C01", n.getClaimBullets().get(0).getId());
        assertEquals("C02", n.getClaimBullets().get(1).getId());
        assertEquals("C03", n.getClaimBullets().get(2).getId());
        /** 侧别启发式：被告 → defendant；第三人 → third；其余 plaintiff。 */
        assertEquals("defendant", n.getClaimBullets().get(0).getSide());
        assertEquals("third", n.getClaimBullets().get(1).getSide());
        assertEquals("plaintiff", n.getClaimBullets().get(2).getSide());
    }

    @Test
    void keepsConflictingNumberFactsAndRecordsConflicts() {
        /** 同主题不同金额不得静默丢弃。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of("合同总价为1452803元", "合同总价为1500000元"));
        /** 调用整理。 */
        NormalizedOrganize n = normalizer.normalize(org);
        /** 两条都保留。 */
        assertEquals(2, n.getFactBullets().size());
        /** 均打上 conflict 标签。 */
        assertTrue(n.getFactBullets().stream().allMatch(b -> b.getTags().contains("conflict")));
        /** conflicts 记录主题与 bulletIds。 */
        assertFalse(n.getConflicts().isEmpty());
        Map<String, Object> conflict = n.getConflicts().get(0);
        assertNotNull(conflict.get("topic"));
        @SuppressWarnings("unchecked")
        List<String> bulletIds = (List<String>) conflict.get("bulletIds");
        assertEquals(List.of("F01", "F02"), bulletIds);
    }

    @Test
    void doesNotTreatDeterministicGapsAsConflicts() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of("双方签订采购合同"));
        org.setPendingChecks(List.of(
                "[待补证][P0] 待补项目方支付97%凭证",
                "[AI归纳][P2] 需核实主体资格",
                "[冲突待核][P0] 合同金额记载互斥"));
        var gap = new com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck();
        gap.setCheckId("CONTRACT:PROJECT_PAYMENT_97");
        gap.setKind("DETERMINISTIC_GAP");
        gap.setMessage("待补项目方支付97%凭证");
        var conflict = new com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck();
        conflict.setCheckId("CONFLICT:FACT:A:B");
        conflict.setKind("CONFLICT");
        conflict.setMessage("冲突字段：合同金额");
        org.setPendingCheckItems(List.of(gap, conflict));

        NormalizedOrganize n = normalizer.normalize(org);
        assertEquals(1, n.getConflicts().size());
        assertTrue(String.valueOf(n.getConflicts().get(0).get("topic")).contains("合同金额"));
        assertFalse(String.valueOf(n.getConflicts().get(0).get("topic")).contains("97%"));
    }

    @Test
    void capsFactsAndCountsOmitted() {
        /** 超过 24 条事实时按时间序截断并累计 omittedCount。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        List<String> facts = new ArrayList<>();
        for (int i = 1; i <= 26; i++) {
            facts.add("独立事实要点第" + i + "条内容UNIQUE" + (char) ('A' + i - 1));
        }
        org.setFacts(facts);
        /** 调用整理。 */
        NormalizedOrganize n = normalizer.normalize(org);
        assertEquals(24, n.getFactBullets().size());
        assertEquals("F01", n.getFactBullets().get(0).getId());
        assertEquals("F24", n.getFactBullets().get(23).getId());
        assertEquals(2, n.getOmittedCount());
        assertTrue(n.getFactBullets().get(0).getText().contains("1"));
        assertTrue(n.getConflicts().isEmpty());
    }

    @Test
    void dedupsFullwidthDigitsViaFingerprint() {
        /** 全角数字与半角数字视为同一指纹。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        org.setFacts(List.of("总价１４５元", "总价145元"));
        /** 调用整理。 */
        NormalizedOrganize n = normalizer.normalize(org);
        assertEquals(1, n.getFactBullets().size());
        assertEquals("F01", n.getFactBullets().get(0).getId());
    }

    @Test
    void nullSnapshotYieldsEmptyResult() {
        /** 空输入不得抛异常，返回空整理对象。 */
        NormalizedOrganize n = normalizer.normalize(null);
        assertNotNull(n);
        assertTrue(n.getFactBullets().isEmpty());
        assertTrue(n.getClaimBullets().isEmpty());
        assertEquals(0, n.getOmittedCount());
    }

    @Test
    void splitsOnDelimitersAndHardChunksWhenNoDelimiter() {
        /** 超长且含句号/分号的事实应拆成多条；无分隔符的超长事实走硬切。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        String withDelims = "甲".repeat(80) + "。" + "乙".repeat(80) + "；" + "丙".repeat(80);
        String noDelim = "硬切前段" + "丁".repeat(100) + "硬切后段" + "戊".repeat(100);
        org.setFacts(List.of(withDelims, noDelim));
        NormalizedOrganize n = normalizer.normalize(org);
        /** 每条 bullet 不得超过 SPLIT_OVER。 */
        assertTrue(n.getFactBullets().stream().allMatch(b -> b.getText().length() <= 120));
        /** 原文不得原样保留为单条。 */
        assertTrue(withDelims.length() > 120);
        assertTrue(noDelim.length() > 120);
        assertTrue(n.getFactBullets().stream().noneMatch(b -> b.getText().equals(withDelims)));
        assertTrue(n.getFactBullets().stream().noneMatch(b -> b.getText().equals(noDelim)));
        /** 有分隔符时应拆出甲/乙/丙三段。 */
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().equals("甲".repeat(80))));
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().equals("乙".repeat(80))));
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().equals("丙".repeat(80))));
        long delimPieces = n.getFactBullets().stream()
                .filter(b -> b.getText().equals("甲".repeat(80))
                        || b.getText().equals("乙".repeat(80))
                        || b.getText().equals("丙".repeat(80)))
                .count();
        assertEquals(3, delimPieces);
        /** 无分隔符硬切后仍能看到前段标记。 */
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().startsWith("硬切前段")));
    }

    @Test
    void keepsBothConflictLegsWhenCapWouldOrphanOne() {
        /** 23 条独立事实后紧跟一对金额冲突，截断不得只留一条。 */
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        List<String> facts = new ArrayList<>();
        for (int i = 1; i <= 23; i++) {
            facts.add("独立事实要点第" + i + "条内容UNIQUE" + (char) ('A' + i - 1));
        }
        facts.add("合同总价为1452803元");
        facts.add("合同总价为1500000元");
        org.setFacts(facts);
        NormalizedOrganize n = normalizer.normalize(org);
        /** 仍受 24 条上限约束。 */
        assertEquals(24, n.getFactBullets().size());
        assertEquals(1, n.getOmittedCount());
        /** 冲突两腿都在保留集中。 */
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().contains("1452803")));
        assertTrue(n.getFactBullets().stream().anyMatch(b -> b.getText().contains("1500000")));
        assertTrue(n.getFactBullets().stream()
                .filter(b -> b.getText().contains("1452803") || b.getText().contains("1500000"))
                .allMatch(b -> b.getTags().contains("conflict")));
        assertFalse(n.getConflicts().isEmpty());
        @SuppressWarnings("unchecked")
        List<String> bulletIds = (List<String>) n.getConflicts().get(0).get("bulletIds");
        assertEquals(2, bulletIds.size());
        assertTrue(bulletIds.contains("F23") || bulletIds.contains("F24"));
        assertEquals("F01", n.getFactBullets().get(0).getId());
        assertEquals("F24", n.getFactBullets().get(23).getId());
    }
}
