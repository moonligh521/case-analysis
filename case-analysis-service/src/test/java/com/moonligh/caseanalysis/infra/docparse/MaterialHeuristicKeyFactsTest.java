package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class MaterialHeuristicKeyFactsTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void extractsYenAmountWithoutYuanSuffix() {
        String text = "第二条 合同价款及支付 1. 科普设备采购及安装调试费用共计：¥1,452,803.00 分四期支付";
        ObjectNode facts = MaterialHeuristicKeyFacts.build(mapper, "采购合同.pdf", text);
        assertFalse(MaterialKeyFactsMerger.missingMoneySlot(facts));
        String compact = MaterialKeyFactsMerger.renderCompact(facts, "采购合同.pdf");
        assertTrue(compact.contains("1,452,803"), compact);
        assertTrue(compact.contains("分四期") || compact.contains("付款") || compact.contains("支付"), compact);
    }

    @Test
    void extractsCuikuanLabelAmount() {
        String text = "催款项目信息表 对方项目公司 合肥某公司 欠款金额 1016962.1 合计应收";
        ObjectNode facts = MaterialHeuristicKeyFacts.build(mapper, "催款表.xlsx", text);
        assertFalse(MaterialKeyFactsMerger.missingMoneySlot(facts));
        assertTrue(facts.path("transaction").path("contractAmounts").size() >= 1);
    }

    @Test
    void fillMissingMoneyKeepsParties() {
        ObjectNode existing = mapper.createObjectNode();
        existing.putArray("parties").addObject().put("name", "合肥有限公司").put("role", "甲方");
        ObjectNode tx = existing.putObject("transaction");
        tx.putArray("contractAmounts");
        tx.putArray("paymentTerms");

        String text = "甲 方：合肥有限公司 乙 方：苏州有限公司 共计：¥1,452,803.00元 分四期向乙方支付";
        ObjectNode filled =
                MaterialHeuristicKeyFacts.fillMissingMoneySlots(mapper, existing, "采购合同.pdf", text);
        assertTrue(filled.path("parties").size() >= 1);
        assertFalse(MaterialKeyFactsMerger.missingMoneySlot(filled));
        assertTrue(filled.path("transaction").path("contractAmounts").size() >= 1);
    }

    @Test
    void partiesOnlyStillMissingMoney() {
        ObjectNode existing = mapper.createObjectNode();
        existing.putArray("parties").addObject().put("name", "甲公司").put("role", "甲方");
        existing.putObject("transaction").putArray("contractAmounts");
        assertTrue(MaterialKeyFactsMerger.missingMoneySlot(existing));
    }

    @Test
    void preservesEveryPaymentClauseInOneContractSection() {
        String text = "【附件：采购合同.pdf｜第 3/36 页】\n第二条 合同价款及支付\n"
                + "3.1、合同签订后，甲方收到项目方支付30%后，向乙方支付30%，收到发票后7个工作日内支付。\n"
                + "3.2、货物到货并初验合格后，甲方支付30%。\n"
                + "3.3、终验合格且项目方付款至97%后，甲方支付37%。\n"
                + "3.4、质保金3%，质保期届满无质量问题后支付。\n第三条 交付";

        ObjectNode facts = MaterialHeuristicKeyFacts.build(mapper, "采购合同.pdf", text);
        assertTrue(facts.path("transaction").path("paymentTerms").size() >= 4);
        assertTrue(facts.path("transaction").path("paymentTerms").get(0).path("phase").asText().equals("3.1"));
        assertTrue(facts.path("transaction").path("paymentTerms").get(3).path("quote").asText().contains("质保金"));
        String compact = MaterialKeyFactsMerger.renderCompact(facts, "采购合同.pdf");
        assertTrue(compact.contains("付款期次 3.1"), compact);
        assertTrue(compact.contains("付款期次 3.4"), compact);
        assertTrue(compact.contains("质保金3%"), compact);
    }

    @Test
    void mergesMissingPhasesWhenModelAlreadyReturnedOnePaymentTerm() {
        ObjectNode existing = mapper.createObjectNode();
        ObjectNode tx = existing.putObject("transaction");
        tx.putArray("contractAmounts").addObject().put("value", "1,452,803元");
        tx.putArray("paymentTerms").addObject().put("phase", "3.1").put("quote", "合同签订后支付30%");
        String text = "3.1、合同签订后支付30%。\n3.2、到货初验合格后支付30%。\n"
                + "3.3、终验合格后支付37%。\n3.4、质保金3%，质保期满支付。\n第四条 交付";

        ObjectNode filled = MaterialHeuristicKeyFacts.fillMissingMoneySlots(mapper, existing, "采购合同.pdf", text);

        assertTrue(filled.path("transaction").path("paymentTerms").size() >= 4);
    }

    @Test
    void preservesClausesWhenOcrOmitsSeparatorAfterClauseNumber() {
        String text = "- 3.1、本合同签订后项目方支付30%且开票后7日支付30%。\n3.2乙方到货初验合格后支付30%。\n"
                + "3.3合同终验合格后支付37%。\n3.4本合同质保期满支付3%。\n第四条 交付";

        ObjectNode facts = MaterialHeuristicKeyFacts.build(mapper, "采购合同.pdf", text);

        assertEquals("3.1", facts.path("transaction").path("paymentTerms").get(0).path("phase").asText());
        assertEquals("3.4", facts.path("transaction").path("paymentTerms").get(3).path("phase").asText());
    }
}
