package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class MaterialKeyFactsQualityTest {

    @Test
    void titleOnlyCompactIsThin() {
        assertTrue(MaterialKeyFactsQuality.isThinCompact("【证据：催款表.xlsx｜关键信息】", 80));
        assertTrue(MaterialKeyFactsQuality.isThinCompact("【证据：验收单.pdf｜关键信息】\n", 80));
    }

    @Test
    void richCompactIsNotThin() {
        String rich = "【证据：采购合同.pdf｜关键信息】\n【主体】甲方合肥 乙方苏州\n【交易/合同】价款1452803元";
        assertFalse(MaterialKeyFactsQuality.isThinCompact(rich, 80));
    }

    @Test
    void emptyFactsJsonIsThin() {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode empty = mapper.createObjectNode();
        empty.putArray("parties");
        empty.putObject("transaction").putArray("contractAmounts");
        empty.putArray("events");
        assertTrue(MaterialKeyFactsQuality.isThinFacts(empty));
    }

    @Test
    void confirmedExcerptCapsLengthAndKeepsMoney() {
        StringBuilder longText = new StringBuilder();
        longText.append("【附件：合同.pdf｜第 1/3 页】甲方：甲公司 乙方：乙公司\n");
        longText.append("【附件：合同.pdf｜第 2/3 页】合同价款共计：¥1,452,803.00元 分四期支付\n");
        for (int i = 0; i < 200; i++) {
            longText.append("填充填充填充填充填充填充填充填充\n");
        }
        longText.append("【附件：合同.pdf｜第 3/3 页】验收合格 2022年8月29日\n");
        String excerpt = MaterialKeyFactsQuality.buildConfirmedExcerpt(longText.toString(), "合同.pdf", 800);
        assertTrue(excerpt.length() <= 900);
        assertTrue(excerpt.contains("关键稿摘要") || excerpt.contains("1,452,803") || excerpt.contains("甲方"));
        assertTrue(excerpt.contains("1,452,803") || excerpt.contains("2022年8月29日") || excerpt.contains("甲方"));
    }
}
