package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import java.sql.PreparedStatement;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;

/**
 * 异步落库 recorder 单测。
 */
class AsyncJdbcLlmUsageRecorderTest {

    private JdbcTemplate jdbcTemplate;
    private LlmUsageProperties properties;

    @BeforeEach
    void setUp() {
        jdbcTemplate = Mockito.mock(JdbcTemplate.class);
        properties = new LlmUsageProperties();
        properties.setQueueCapacity(4);
        properties.setBatchSize(10);
    }

    private LlmUsageRecord sample() {
        return LlmUsageRecord.of(
                LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                new DefaultUsage(10, 20), 100L);
    }

    // 入队后由 drainAndFlush 批量写入
    @Test
    void enqueuedRecordsAreBatchWritten() {
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        recorder.record(sample());
        recorder.record(sample());

        assertEquals(2, recorder.drainAndFlush());
        verify(jdbcTemplate)
                .batchUpdate(anyString(), anyCollection(), anyInt(), any());
    }

    // 队列满时丢弃而非阻塞：业务线程绝不能被挂住
    @Test
    void queueFullDropsInsteadOfBlockingCallerThread() {
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());

        long t0 = System.currentTimeMillis();
        // 容量 4，塞 40 条
        for (int i = 0; i < 40; i++) {
            recorder.record(sample());
        }
        long elapsed = System.currentTimeMillis() - t0;

        assertTrue(elapsed < 1000, "入队不得阻塞业务线程，实际耗时 " + elapsed + "ms");
        assertEquals(36, recorder.droppedCount());
        assertEquals(4, recorder.drainAndFlush());
    }

    // 开关关闭时整体空转，不入队也不写库
    @Test
    void disabledRecorderIsNoOp() {
        properties.setEnabled(false);
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());

        recorder.record(sample());

        assertEquals(0, recorder.drainAndFlush());
        verify(jdbcTemplate, never())
                .batchUpdate(anyString(), anyCollection(), anyInt(), any());
    }

    // 空队列不应发起写库
    @Test
    void emptyQueueDoesNotHitDatabase() {
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());

        assertEquals(0, recorder.drainAndFlush());
        verify(jdbcTemplate, never())
                .batchUpdate(anyString(), anyCollection(), anyInt(), any());
    }

    // 写库抛异常不得外抛：埋点失败不能影响业务
    @Test
    void databaseFailureIsSwallowed() {
        Mockito.doThrow(new RuntimeException("db down"))
                .when(jdbcTemplate)
                .batchUpdate(anyString(), anyCollection(), anyInt(), any());
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        recorder.record(sample());

        assertEquals(1, recorder.drainAndFlush());
    }

    // SQL 列、占位符与参数索引必须一一对应，避免静默写错 token 指标
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void batchSetterMapsEveryColumnToItsParameterIndex() throws Exception {
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        // 21 个绑定值必须互不重复，否则参数索引换位时断言仍会通过
        LlmUsageRecord record = new LlmUsageRecord(
                LlmCallStageEnum.CA_P04,
                LlmCallChannelEnum.TEXT_CHAT,
                "qwen-plus",
                "sess-1",
                "att-1",
                "tenant-1",
                "CASE_ANALYSIS",
                "agg-1",
                "run-1",
                "ANALYSIS_P04",
                "bundle-1",
                10,
                20,
                30,
                400L,
                LlmUsageStatusEnum.FAILED,
                "TimeoutException",
                "WF_MATERIAL",
                "MAT_ORGANIZE",
                "V2.0",
                "abc123hash");
        recorder.record(record);

        assertEquals(1, recorder.drainAndFlush());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<ParameterizedPreparedStatementSetter<LlmUsageRecord>> setterCaptor =
                ArgumentCaptor.forClass(ParameterizedPreparedStatementSetter.class);
        verify(jdbcTemplate)
                .batchUpdate(sqlCaptor.capture(), anyCollection(), anyInt(), setterCaptor.capture());

        String sql = sqlCaptor.getValue();
        String columns = sql.substring(sql.indexOf('(') + 1, sql.indexOf(')'));
        long columnCount = columns.chars().filter(ch -> ch == ',').count() + 1;
        long placeholderCount = sql.chars().filter(ch -> ch == '?').count();
        assertEquals(columnCount, placeholderCount);
        assertEquals(21, columnCount);
        assertEquals(21, placeholderCount);

        PreparedStatement ps = Mockito.mock(PreparedStatement.class);
        setterCaptor.getValue().setValues(ps, record);
        verify(ps).setInt(1, 204);
        verify(ps).setInt(2, 1);
        verify(ps).setString(3, "qwen-plus");
        verify(ps).setString(4, "sess-1");
        verify(ps).setString(5, "att-1");
        verify(ps).setString(6, "tenant-1");
        verify(ps).setString(7, "CASE_ANALYSIS");
        verify(ps).setString(8, "agg-1");
        verify(ps).setString(9, "run-1");
        verify(ps).setString(10, "ANALYSIS_P04");
        verify(ps).setString(11, "bundle-1");
        verify(ps).setString(12, "WF_MATERIAL");
        verify(ps).setString(13, "MAT_ORGANIZE");
        verify(ps).setString(14, "V2.0");
        verify(ps).setString(15, "abc123hash");
        verify(ps).setInt(16, 10);
        verify(ps).setInt(17, 20);
        verify(ps).setInt(18, 30);
        verify(ps).setInt(19, 400);
        verify(ps).setInt(20, 2);
        verify(ps).setString(21, "TimeoutException");
        verifyNoMoreInteractions(ps);
    }

    // 单条脏记录不得因空必填字段拖垮整批
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void nullRequiredFieldsUseSafeFallbacks() throws Exception {
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        LlmUsageRecord record = new LlmUsageRecord(
                null, null, null, null, null,
                1, 2, 3, 4L, null, null);
        recorder.record(record);
        assertEquals(1, recorder.drainAndFlush());

        ArgumentCaptor<ParameterizedPreparedStatementSetter<LlmUsageRecord>> setterCaptor =
                ArgumentCaptor.forClass(ParameterizedPreparedStatementSetter.class);
        verify(jdbcTemplate)
                .batchUpdate(anyString(), anyCollection(), anyInt(), setterCaptor.capture());
        PreparedStatement ps = Mockito.mock(PreparedStatement.class);
        setterCaptor.getValue().setValues(ps, record);

        verify(ps).setInt(1, 999);
        verify(ps).setInt(2, 0);
        verify(ps).setString(3, "");
        verify(ps).setString(4, null);
        verify(ps).setString(5, null);
        verify(ps).setString(6, null);
        verify(ps).setString(7, null);
        verify(ps).setString(8, null);
        verify(ps).setString(9, null);
        verify(ps).setString(10, null);
        verify(ps).setString(11, null);
        verify(ps).setString(12, null);
        verify(ps).setString(13, null);
        verify(ps).setString(14, null);
        verify(ps).setString(15, null);
        verify(ps).setInt(16, 1);
        verify(ps).setInt(17, 2);
        verify(ps).setInt(18, 3);
        verify(ps).setInt(19, 4);
        verify(ps).setInt(20, 0);
        verify(ps).setString(21, null);
        verifyNoMoreInteractions(ps);
    }

    // 即使底层抛出 Error，唯一 writer 也必须继续消费后续记录
    @Test
    void writerSurvivesErrorFromBatchWrite() throws Exception {
        CountDownLatch firstAttempt = new CountDownLatch(1);
        CountDownLatch secondAttempt = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        Mockito.doAnswer(invocation -> {
                    int attempt = attempts.incrementAndGet();
                    if (attempt == 1) {
                        firstAttempt.countDown();
                        throw new AssertionError("driver linkage failure");
                    }
                    secondAttempt.countDown();
                    return new int[0][];
                })
                .when(jdbcTemplate)
                .batchUpdate(anyString(), anyCollection(), anyInt(), any());
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        recorder.start();
        try {
            recorder.record(sample());
            assertTrue(firstAttempt.await(2, TimeUnit.SECONDS), "writer 未处理首条记录");

            recorder.record(sample());
            assertTrue(secondAttempt.await(2, TimeUnit.SECONDS), "Error 后 writer 已停止");
        } finally {
            recorder.stop();
        }
    }

    @Test
    void caseAnalysisWithoutSessionCountsAsOrphan() {
        LlmUsageSessionAccumulator acc = new LlmUsageSessionAccumulator();
        AsyncJdbcLlmUsageRecorder recorder = new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, acc);
        recorder.record(LlmUsageRecord.of(
                LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                new DefaultUsage(1, 1), 1L));
        assertEquals(1, recorder.orphanCount());
    }

    @Test
    void flushPendingDrainsQueue() {
        AsyncJdbcLlmUsageRecorder recorder =
                new AsyncJdbcLlmUsageRecorder(properties, jdbcTemplate, new LlmUsageSessionAccumulator());
        recorder.record(sample());
        recorder.flushPending();
        assertEquals(0, recorder.drainAndFlush());
        verify(jdbcTemplate).batchUpdate(anyString(), anyCollection(), anyInt(), any());
    }
}
