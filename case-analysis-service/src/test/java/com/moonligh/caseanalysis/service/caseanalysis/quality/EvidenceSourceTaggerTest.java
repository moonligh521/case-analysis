package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSourceKind;
import org.junit.jupiter.api.Test;

class EvidenceSourceTaggerTest {

    @Test
    void parseExplicitLabels() {
        var t = EvidenceSourceTagger.parse("[文件] 采购合同约定总价145万");
        assertEquals(EvidenceSourceKind.FILE, t.kind());
        assertEquals("采购合同约定总价145万", t.text());
    }

    @Test
    void inferCaseAndStatute() {
        assertEquals(
                EvidenceSourceKind.CASE_SEARCH,
                EvidenceSourceTagger.parse("（2023）苏05民终123号 支持价款请求").kind());
        assertEquals(
                EvidenceSourceKind.STATUTE_SEARCH,
                EvidenceSourceTagger.parse("《中华人民共和国民法典》第五百七十七条").kind());
    }

    @Test
    void contractBookTitleIsNotStatute() {
        String fact =
                "[用户陈述] 2022年7月11日签订《科普展品采购项目采购合同书》，约定提供科普设施设备";
        var t = EvidenceSourceTagger.parse(fact);
        assertEquals(EvidenceSourceKind.USER_INPUT, t.kind());
        String tagged = EvidenceSourceTagger.ensureTagged(fact);
        assertTrue(tagged.startsWith("[用户陈述]"), tagged);
        assertFalse(tagged.startsWith("[AI分析]"), tagged);
        assertTrue(tagged.contains("科普展品采购项目采购合同书"), tagged);
        assertEquals("用户录入", EvidenceSourceTagger.displayBadge(tagged));
    }

    @Test
    void materialProvenanceKeptWithoutFileWrap() {
        String withUser = "[用户陈述][材料:验收单.pdf] 2022年8月29日到货验收完成";
        assertEquals(EvidenceSourceKind.FILE, EvidenceSourceTagger.parse(withUser).kind());
        assertTrue(EvidenceSourceTagger.ensureTagged(withUser).contains("[材料:验收单.pdf]"));
        assertEquals("验收单.pdf", EvidenceSourceTagger.displayBadge(withUser));

        String materialOnly = "[材料:验收单.pdf] 2022年8月29日到货验收完成";
        assertEquals(EvidenceSourceKind.FILE, EvidenceSourceTagger.parse(materialOnly).kind());
        assertEquals(materialOnly, EvidenceSourceTagger.ensureTagged(materialOnly));
        assertTrue(EvidenceSourceTagger.isAnchoredFact(materialOnly));
    }

    @Test
    void unwrapMistakenAiWrapAroundUserProvenance() {
        String wrapped = "[AI分析] [用户陈述] 口头约定延期交货";
        String fixed = EvidenceSourceTagger.ensureTagged(wrapped);
        assertTrue(fixed.startsWith("[用户陈述]"), fixed);
        assertTrue(EvidenceSourceTagger.isAnchoredFact(fixed));
    }

    @Test
    void ensureTaggedDefaultsToAi() {
        String out = EvidenceSourceTagger.ensureTagged("可能构成付款抗辩");
        assertTrue(out.startsWith("[AI分析]"));
        assertFalse(EvidenceSourceTagger.isAnchoredFact(out));
    }

    @Test
    void formatIdempotent() {
        String once = EvidenceSourceTagger.format(EvidenceSourceKind.FILE, "验收日2022-08-29");
        String twice = EvidenceSourceTagger.format(EvidenceSourceKind.FILE, once);
        assertEquals("[文件] 验收日2022-08-29", twice);
    }

    @Test
    void codeIsNumericEnum() {
        assertEquals(1, EvidenceSourceKind.FILE.code());
        assertEquals(2, EvidenceSourceKind.AI_ANALYSIS.code());
        assertEquals(3, EvidenceSourceKind.STATUTE_SEARCH.code());
        assertEquals(4, EvidenceSourceKind.CASE_SEARCH.code());
        assertEquals(5, EvidenceSourceKind.USER_INPUT.code());
        assertEquals(EvidenceSourceKind.FILE, EvidenceSourceKind.fromCodeOrLabel("1"));
        assertEquals(EvidenceSourceKind.CASE_SEARCH, EvidenceSourceKind.fromCodeOrLabel("4"));
        assertEquals(EvidenceSourceKind.USER_INPUT, EvidenceSourceKind.fromCodeOrLabel("5"));
        assertEquals(EvidenceSourceKind.USER_INPUT, EvidenceSourceKind.fromCodeOrLabel("用户录入"));
    }

    @Test
    void userStatementLogsAsUserInputNotFile() {
        String fact = "[用户陈述] 被告尚欠款1016962.10元";
        var tagged = EvidenceSourceTagger.parse(fact);
        assertEquals(EvidenceSourceKind.USER_INPUT, tagged.kind());
        assertEquals("用户录入", tagged.kind().label());
        assertEquals(EvidenceSourceKind.USER_INPUT, EvidenceSourceKind.fromCodeOrLabel("USER"));
    }
}
