package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * JSON 解析辅助单测（去 code fence、取首个 JSON 对象、失败抛中文异常）。
 */
class CaseAnalysisJsonSupportTest {

    // 验证裸 JSON 直接返回
    @Test
    void extractJsonObjectPlainJson() {
        // 准备裸 JSON
        String raw = "{\"a\":1,\"b\":2}";
        // 调用解析
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        // 应原样返回
        assertEquals(raw, json);
    }

    // 验证带 code fence 的 JSON 去围栏后返回
    @Test
    void extractJsonObjectStripsCodeFence() {
        // 准备带围栏文本
        String raw = "```json\n{\"a\":1}\n```";
        // 调用解析
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        // 应返回纯 JSON
        assertEquals("{\"a\":1}", json);
    }

    // 验证带前后说明文字时取首个 JSON 对象
    @Test
    void extractJsonObjectPicksFirstObject() {
        // 准备含说明文本
        String raw = "好的，以下是结果：\n{\"causeOfAction\":\"合同\",\"facts\":[\"f1\"]}\n以上。";
        // 调用解析
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        // 应返回首个 JSON 对象
        assertEquals("{\"causeOfAction\":\"合同\",\"facts\":[\"f1\"]}", json);
    }

    // 验证带前置说明 + ```json 围栏时仍能提取 JSON
    @Test
    void extractJsonObjectStripsCodeFenceWhenNotAtStart() {
        String raw = "先给结论：下面是 JSON。\n```json\n{\"a\":1,\"b\":2}\n```\n后续补充。";
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        assertEquals("{\"a\":1,\"b\":2}", json);
    }

    // 验证 JSON 内嵌大括号字符串仍能正确配对
    @Test
    void extractJsonObjectHandlesNestedBraces() {
        // 准备嵌套 JSON
        String raw = "{\"outer\":{\"inner\":1},\"tail\":2}";
        // 调用解析
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        // 应返回完整对象
        assertEquals(raw, json);
    }

    // 验证 JSON 内含大括号字面量时不被误判
    @Test
    void extractJsonObjectHandlesBraceInString() {
        // 准备含大括号字面量的 JSON
        String raw = "{\"text\":\"这里有个 } 符号\"}";
        // 调用解析
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        // 应返回完整对象
        assertEquals(raw, json);
    }

    // 验证空输入抛中文异常
    @Test
    void extractJsonObjectThrowsOnEmpty() {
        // 空串应抛异常
        IllegalStateException ex1 = assertThrows(IllegalStateException.class,
                () -> CaseAnalysisJsonSupport.extractJsonObject(""));
        // 异常信息为中文
        assertTrue(ex1.getMessage().contains("为空"));
        // null 应抛异常
        IllegalStateException ex2 = assertThrows(IllegalStateException.class,
                () -> CaseAnalysisJsonSupport.extractJsonObject(null));
        // 异常信息为中文
        assertTrue(ex2.getMessage().contains("为空"));
    }

    // 验证无 JSON 对象抛中文异常
    @Test
    void extractJsonObjectThrowsWhenNoBrace() {
        // 准备无大括号文本
        String raw = "这是一段纯文本";
        // 应抛异常
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> CaseAnalysisJsonSupport.extractJsonObject(raw));
        // 异常信息含中文
        assertTrue(ex.getMessage().contains("未包含"));
    }

    // 验证大括号不配对抛中文异常
    @Test
    void extractJsonObjectThrowsWhenUnbalanced() {
        // 准备不配对 JSON
        String raw = "{\"a\":1";
        // 应抛异常
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> CaseAnalysisJsonSupport.extractJsonObject(raw));
        // 异常信息含中文
        assertTrue(ex.getMessage().contains("不配对"));
    }

    // 验证 disputes 数组截断时可抢救已完整对象
    @Test
    void extractJsonObjectSalvagesTruncatedDisputesArray() {
        String raw = """
                {"disputes":[
                  {"id":"1","title":"付款条件是否成就","factBasis":"首期已付","retrievalQuery":"技术合同 付款条件","elaboration":""},
                  {"id":"2","title":"质保期是否届满","factBasis":"用户称2022年8
                """;
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        assertTrue(json.contains("\"id\":\"1\""));
        assertTrue(json.contains("付款条件是否成就"));
        assertFalse(json.contains("\"id\":\"2\""));
        assertDoesNotThrow(() -> new com.fasterxml.jackson.databind.ObjectMapper().readTree(json));
    }

    // 验证 retrievalQuery 死循环截断时可强制闭合抢救首条
    @Test
    void extractJsonObjectRepairsTruncatedMidRetrievalQuery() throws Exception {
        String loop = "合同款支付条件是否成就？".repeat(80);
        String raw = "{\"disputes\":[{\"id\":\"1\",\"title\":\"合同款支付条件是否成就？\",\"factBasis\":\"已签约欠款\",\"retrievalQuery\":\""
                + loop;
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        assertEquals(1, node.get("disputes").size());
        assertEquals("1", node.get("disputes").get(0).get("id").asText());
        String q = node.get("disputes").get(0).get("retrievalQuery").asText();
        assertTrue(q.length() <= 60);
        assertFalse(q.contains("合同款支付条件是否成就？合同款支付条件是否成就？合同款"));
    }

    // 验证标题字符串中途截断也可抢救
    @Test
    void extractJsonObjectRepairsTruncatedTitleString() throws Exception {
        String raw = "{\"disputes\":[{\"id\":\"1\",\"title\":\"未闭合";
        String json = CaseAnalysisJsonSupport.extractJsonObject(raw);
        var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        assertEquals("1", node.get("disputes").get(0).get("id").asText());
    }

    @Test
    void repairUnescapedInnerQuotesFixesOcrQuoteInFacts() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String broken = "{\"facts\":[\"[文件]合同第3.1条约定（OCR截断于\"3.1条后续\")],\"claims\":[]}";
        String repaired = CaseAnalysisJsonSupport.repairUnescapedInnerQuotes(broken);
        assertTrue(repaired.contains("于\\\"3.1条"), repaired);
        mapper.readTree(repaired);
    }

    @Test
    void ensureJacksonParseableRepairsUnescapedQuoteInFacts() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String broken = "{\"facts\":[\"[文件]合同第3.1条约定（OCR截断于\"3.1条后续\")],\"claims\":[]}";
        String fixed = CaseAnalysisJsonSupport.ensureJacksonParseable(mapper, broken);
        var node = mapper.readTree(fixed);
        assertEquals(1, node.get("facts").size());
        assertTrue(node.get("facts").get(0).asText().contains("3.1条"));
    }

    @Test
    void repairUnescapedInnerQuotesKeepsValidJson() {
        String ok = "{\"causeOfAction\":\"买卖合同\",\"facts\":[\"正常事实\"]}";
        assertEquals(ok, CaseAnalysisJsonSupport.repairUnescapedInnerQuotes(ok));
    }

    // 验证 analysisFocus 数组可纠正为分号拼接字符串
    @Test
    void coerceArrayFieldsToJoinedString() throws Exception {
        // ObjectMapper
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        // 模型常见错误形态
        String raw = "{\"analysisFocus\":[\"未验收\",\"逾期办证\"],\"summary\":\"s\"}";
        // 纠正
        String fixed = CaseAnalysisJsonSupport.coerceArrayFieldsToJoinedString(
                mapper, raw, "analysisFocus");
        // 读回
        var node = mapper.readTree(fixed);
        // 应为字符串
        assertEquals("未验收；逾期办证", node.get("analysisFocus").asText());
    }

    @Test
    void normalizeExtendDerivesQuestionsFromItemsAndIgnoresQuestionsOnly() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String withItems = "{\"items\":[{\"question\":\"能否主张违约金\",\"answer\":\"行动：核对合同。风险：不得径认到期。\"}]}";
        var node = mapper.readTree(CaseAnalysisJsonSupport.normalizeExtendJson(mapper, withItems));
        assertEquals(1, node.get("questions").size());
        assertEquals("能否主张违约金", node.get("questions").get(0).asText());

        String questionsOnly = "{\"questions\":[\"能否主张违约金\",\"时效是否经过\"]}";
        var empty = mapper.readTree(CaseAnalysisJsonSupport.normalizeExtendJson(mapper, questionsOnly));
        assertTrue(empty.get("items") == null || empty.get("items").isEmpty());
        assertTrue(empty.get("questions") == null || empty.get("questions").isEmpty());
    }
}
