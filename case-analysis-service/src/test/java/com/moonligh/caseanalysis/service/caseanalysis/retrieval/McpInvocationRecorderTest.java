package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawMcpInvocationLog;
import java.util.List;
import org.junit.jupiter.api.Test;

class McpInvocationRecorderTest {

    @Test
    void redactsAuthAndKeepsTitleArticleSummary() {
        PkuLawMcpInvocationLog.InvocationEvent event = new PkuLawMcpInvocationLog.InvocationEvent(
                1L, "mcp-fatiao", "get_law_item_content",
                "{\"title\":\"中华人民共和国民法典\",\"tiao_num\":577,\"authorization\":\"secret-token\"}",
                316L, "SUCCESS", "chars=862 preview=当事人一方", "rr-31",
                "rr-31:plan:payment-condition:0", "payment-condition", "P04");
        List<McpInvocationRecord> records = McpInvocationRecorder.fromEvents(List.of(event), "P04");
        assertEquals(1, records.size());
        McpInvocationRecord record = records.get(0);
        assertEquals("get_law_item_content", record.getTool());
        assertEquals("mcp-fatiao", record.getEndpoint());
        assertEquals("SUCCESS", record.getTransportStatus());
        assertEquals(862, record.getRawResultChars());
        assertEquals(1, record.getAttempt());
        assertTrue(record.getArgumentsSummary().containsKey("title"));
        assertFalse(record.getArgumentsSummary().containsKey("authorization"));
        assertEquals("payment-condition", record.getIssueId());
    }

    @Test
    void recordsFailedTransport() {
        PkuLawMcpInvocationLog.InvocationEvent event = new PkuLawMcpInvocationLog.InvocationEvent(
                2L, "mcp-law", "search_article", "{\"text\":\"买卖合同 付款条件\"}",
                12L, "FAILED", "timeout", "rr-31", "plan-1", "issue-1", "P04");
        McpInvocationRecord record = McpInvocationRecorder.fromEvents(List.of(event), "P04").get(0);
        assertEquals("FAILED", record.getTransportStatus());
        assertEquals(0, record.getParsedCount());
    }
}
