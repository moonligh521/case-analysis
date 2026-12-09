package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.jdbc.core.JdbcTemplate;

class CaseAnalysisSessionUsageSummaryTest {

    private JdbcTemplate jdbc;
    private LlmUsageSessionAccumulator acc;
    private AsyncJdbcLlmUsageRecorder recorder;
    private CaseAnalysisSessionUsageSummary summary;

    @BeforeEach
    void setUp() {
        jdbc = Mockito.mock(JdbcTemplate.class);
        acc = new LlmUsageSessionAccumulator();
        recorder = Mockito.mock(AsyncJdbcLlmUsageRecorder.class);
        summary = new CaseAnalysisSessionUsageSummary(jdbc, acc, recorder, new ObjectMapper());
    }

    @Test
    void materialTokensDoNotEnterSessionTotal() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(10, 20), 1L));
            return null;
        });
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of(
                        "attachment_id", "att-1",
                        "calls", 12,
                        "tokens", 9000)));

        summary.refresh("s1", List.of("att-1"), false);

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), cap.capture());
        String sql = upsertSql(sqlCap);
        assertTrue(sql.contains("biz_type"));
        assertTrue(sql.contains("'案情分析'"));
        Object[] args = upsertArgs(sqlCap, cap);
        // 列序见实现：session_id, call_count, prompt, completion, total, breakdown, matAtt, matCall, matTok, matMiss, regenInc
        // biz_type 为 SQL 字面量 '案情分析'，不在 args 中
        assertEquals("s1", args[0]);
        assertEquals(1, args[1]);
        assertEquals(30, args[4]);
        assertEquals(1, args[6]);
        assertEquals(12, args[7]);
        assertEquals(9000, args[8]);
        assertEquals(0, args[9]);
    }

    @Test
    void missingAttachmentIncrementsMissingCount() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        summary.refresh("s1", List.of("att-ghost"), false);
        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), cap.capture());
        Object[] args = upsertArgs(sqlCap, cap);
        assertEquals(1, args[6]);
        assertEquals(0, args[7]);
        assertEquals(0, args[8]);
        assertEquals(1, args[9]);
    }

    @Test
    void regenIncrementsCounter() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        summary.refresh("s1", List.of(), true);
        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), cap.capture());
        assertEquals(1, cap.getValue()[10]);
    }

    @Test
    void emptySessionIdIsNoOp() {
        summary.refresh("  ", List.of(), false);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void materialQueryFailureStillUpsertsLedgerTotals() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(10, 20), 1L));
            return null;
        });
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenThrow(new RuntimeException("detail table down"));

        List<String> attachments = List.of("att-1", "att-2");
        summary.refresh("s1", attachments, false);

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), cap.capture());
        Object[] args = upsertArgs(sqlCap, cap);
        assertEquals(30, args[4]);
        assertEquals(attachments.size(), args[6]);
        assertEquals(0, args[7]);
        assertEquals(0, args[8]);
        assertEquals(attachments.size(), args[9]);
    }

    @Test
    void finalizeDocumentDraftWritesBizTypeAndZeroMaterials() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("s-doc"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.DRAFT_BODY, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(15, 25), 1L));
            return null;
        });

        summary.finalizeDocumentDraft("s-doc");

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), argsCap.capture());
        String sql = sqlCap.getAllValues().stream()
                .filter(s -> s.contains("文书生成"))
                .findFirst()
                .orElse("");
        assertTrue(sql.contains("biz_type"));
        assertTrue(sql.contains("文书生成"));
        Object[] args = argsCap.getAllValues().stream()
                .filter(a -> a != null && a.length > 4 && "s-doc".equals(a[0]))
                .findFirst()
                .orElseGet(() -> argsCap.getValue());
        assertEquals("s-doc", args[0]);
        assertEquals(1, args[1]);
        assertEquals(40, args[4]);
        assertEquals(0, args[6]);
        assertEquals(0, args[7]);
        assertEquals(0, args[8]);
        assertEquals(0, args[9]);
        verify(jdbc).update(contains("finalized"), eq("s-doc"));
    }

    @Test
    void finalizeDocumentDraftEmptySessionIdIsNoOp() {
        summary.finalizeDocumentDraft("  ");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void seedFromDbThenAddKeepsPriorTotals() {
        when(jdbc.queryForList(contains("legal_llm_token_usage_session"), any(Object[].class)))
                .thenReturn(List.of(Map.of(
                        "call_count", 2,
                        "prompt_tokens", 10,
                        "completion_tokens", 20,
                        "total_tokens", 30,
                        "stage_breakdown_json", "{\"203\":{\"calls\":1,\"total\":30}}")));
        when(jdbc.queryForList(contains("stage_code"), any(Object[].class)))
                .thenReturn(List.of());

        summary.seedFromDb("s1");
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            acc.add(LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P04, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(5, 5), 1L));
            return null;
        });
        summary.refresh("s1", List.of(), false);

        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(anyString(), cap.capture());
        Object[] args = cap.getValue();
        assertEquals(3, args[1]);
        assertEquals(40, args[4]);
    }

    @Test
    void refreshBackfillsSessionIdOnMaterialUsageRows() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        summary.refresh("s1", List.of("att-1", "att-2"), false);

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), argsCap.capture());

        boolean found = false;
        List<String> sqls = sqlCap.getAllValues();
        List<Object[]> argsList = argsCap.getAllValues();
        for (int i = 0; i < sqls.size(); i++) {
            String sql = sqls.get(i);
            if (isMaterialSessionBackfillSql(sql)) {
                found = true;
                Object[] args = argsList.get(i);
                assertEquals("s1", args[0]);
                assertEquals("att-1", args[1]);
                assertEquals("att-2", args[2]);
                assertTrue(sql.contains("session_id"));
                assertTrue(sql.contains("attachment"));
                assertTrue(sql.contains("101"));
                assertTrue(sql.contains("103"));
                assertTrue(sql.contains("IS NULL") || sql.contains("session_id = ''"));
            }
        }
        assertTrue(found, "expected UPDATE backfill of session_id on attachment usage rows");
    }

    @Test
    void backfillFailureDoesNotBreakRefresh() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.update(contains("attachment_id"), any(Object[].class)))
                .thenThrow(new RuntimeException("backfill down"));

        summary.refresh("s1", List.of("att-1"), false);

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> cap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, Mockito.atLeastOnce()).update(sqlCap.capture(), cap.capture());
        Object[] args = upsertArgs(sqlCap, cap);
        assertEquals("s1", args[0]);
        assertEquals(1, args[6]);
    }

    private static boolean isMaterialSessionBackfillSql(String sql) {
        if (sql == null) {
            return false;
        }
        String compact = sql.replaceAll("\\s+", " ").toLowerCase();
        return compact.contains("update legal_llm_token_usage")
                && !compact.contains("legal_llm_token_usage_session")
                && compact.contains("attachment_id")
                && compact.contains("session_id");
    }

    private static String upsertSql(ArgumentCaptor<String> sqlCap) {
        return sqlCap.getAllValues().stream()
                .filter(s -> s != null && s.contains("legal_llm_token_usage_session"))
                .findFirst()
                .orElse("");
    }

    private static Object[] upsertArgs(ArgumentCaptor<String> sqlCap, ArgumentCaptor<Object[]> argsCap) {
        List<String> sqls = sqlCap.getAllValues();
        List<Object[]> args = argsCap.getAllValues();
        for (int i = 0; i < sqls.size(); i++) {
            String sql = sqls.get(i);
            if (sql != null && sql.contains("legal_llm_token_usage_session")) {
                return args.get(i);
            }
        }
        return argsCap.getValue();
    }
}
