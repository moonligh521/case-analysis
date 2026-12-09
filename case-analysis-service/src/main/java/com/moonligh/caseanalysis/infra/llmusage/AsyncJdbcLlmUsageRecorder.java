package com.moonligh.caseanalysis.infra.llmusage;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * token 明细异步落库：业务线程只入队，单写线程批量 insert。
 * <p>队列满时丢弃并计数，绝不阻塞业务线程——埋点是旁路，慢一点可以，拖住主链不行。</p>
 */
@Log4j2
@Component
public class AsyncJdbcLlmUsageRecorder implements LlmUsageRecorder {

    private static final int UNKNOWN_CODE = 0;

    private static final String INSERT_SQL =
            """
            INSERT INTO legal_llm_token_usage
            (stage_code, channel_code, model_name, session_id, attachment_id,
             tenant_id, aggregate_type, aggregate_id, run_id, platform_stage_code, release_bundle_id,
             workflow_code, alias_code, prompt_version_no, prompt_hash,
             prompt_tokens, completion_tokens, total_tokens, duration_ms, status_code, error_type)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """;

    private final LlmUsageProperties properties;
    private final JdbcTemplate jdbcTemplate;
    private final LlmUsageSessionAccumulator accumulator;
    private final BlockingQueue<LlmUsageRecord> queue;
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong lastDropWarnAtMs = new AtomicLong();
    private final AtomicLong orphans = new AtomicLong();
    private final AtomicLong lastOrphanWarnAtMs = new AtomicLong();

    private volatile boolean running = true;
    private Thread writer;

    public AsyncJdbcLlmUsageRecorder(
            LlmUsageProperties properties,
            JdbcTemplate jdbcTemplate,
            LlmUsageSessionAccumulator accumulator) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.accumulator = accumulator;
        this.queue = new ArrayBlockingQueue<>(Math.max(1, properties.getQueueCapacity()));
    }

    @PostConstruct
    void start() {
        // 未启用则不起线程
        if (!properties.isEnabled()) {
            log.info("token 明细记录未启用");
            return;
        }
        writer = new Thread(this::loop, "llm-usage-writer");
        writer.setDaemon(true);
        writer.setUncaughtExceptionHandler(
                (thread, error) -> log.error("token 明细写线程意外终止：{}", thread.getName(), error));
        writer.start();
        log.info("token 明细记录已启用，队列容量 {}，批量 {}",
                properties.getQueueCapacity(), properties.getBatchSize());
    }

    @Override
    public void record(LlmUsageRecord record) {
        // 关闭或空记录直接忽略
        if (!properties.isEnabled() || record == null) {
            return;
        }
        if (record.stage() != null
                && record.stage().isCaseAnalysis()
                && (record.sessionId() == null || record.sessionId().isBlank())) {
            warnOrphan(orphans.incrementAndGet());
        }
        if (accumulator != null) {
            accumulator.add(record);
        }
        // 非阻塞入队；满则丢弃
        if (!queue.offer(record)) {
            warnDrop(dropped.incrementAndGet());
        }
    }

    /** 队列满累计丢弃条数。 */
    public long droppedCount() {
        return dropped.get();
    }

    public long orphanCount() {
        return orphans.get();
    }

    /** 尽量把队列写完，供材料反查前调用。不阻塞业务超过「当前队列清空」所需的写库时间。 */
    public void flushPending() {
        while (drainAndFlush() > 0) {
            // 排空
        }
    }

    /**
     * 取出一批并写库，返回本批条数。
     * <p>包私有以便测试确定性触发，避免依赖后台线程时序。</p>
     */
    int drainAndFlush() {
        List<LlmUsageRecord> batch = new ArrayList<>(batchSize());
        queue.drainTo(batch, batchSize());
        writeBatch(batch);
        return batch.size();
    }

    // 写线程主循环
    private void loop() {
        while (running) {
            try {
                // 先阻塞等一条，避免空转占 CPU
                LlmUsageRecord head = queue.poll(1, TimeUnit.SECONDS);
                if (head == null) {
                    continue;
                }
                // 把先取出的一条并入批次一起写
                List<LlmUsageRecord> batch = new ArrayList<>(batchSize());
                batch.add(head);
                queue.drainTo(batch, batchSize() - 1);
                writeBatch(batch);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable e) {
                log.error("token 明细写线程异常，将继续消费后续记录", e);
            }
        }
    }

    // 写一批；失败只告警不外抛
    private void writeBatch(List<LlmUsageRecord> batch) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            jdbcTemplate.batchUpdate(INSERT_SQL, batch, batch.size(), this::bind);
        } catch (Throwable e) {
            log.warn("token 明细落库失败，本批 {} 条丢弃：{}", batch.size(), e.getMessage(), e);
        }
    }

    // 参数绑定：列顺序与 INSERT_SQL 一致
    private void bind(PreparedStatement ps, LlmUsageRecord r) throws SQLException {
        // JDBC batch 中任一行被拒都会丢掉整批，因此必填值在绑定边界统一兜底
        ps.setInt(1, r.stage() == null ? LlmCallStageEnum.UNKNOWN.getCode() : r.stage().getCode());
        ps.setInt(2, r.channel() == null ? UNKNOWN_CODE : r.channel().getCode());
        ps.setString(3, r.modelName() == null ? "" : r.modelName());
        ps.setString(4, r.sessionId());
        ps.setString(5, r.attachmentId());
        ps.setString(6, r.tenantId());
        ps.setString(7, r.aggregateType());
        ps.setString(8, r.aggregateId());
        ps.setString(9, r.runId());
        ps.setString(10, r.platformStageCode());
        ps.setString(11, r.releaseBundleId());
        ps.setString(12, r.workflowCode());
        ps.setString(13, r.aliasCode());
        ps.setString(14, r.promptVersionNo());
        ps.setString(15, r.promptHash());
        ps.setInt(16, r.promptTokens());
        ps.setInt(17, r.completionTokens());
        ps.setInt(18, r.totalTokens());
        // duration_ms 是 INT 列，超范围时钳到上限
        ps.setInt(19, (int) Math.min(r.durationMs(), Integer.MAX_VALUE));
        ps.setInt(20, r.status() == null ? UNKNOWN_CODE : r.status().getCode());
        ps.setString(21, r.errorType());
    }

    // 批量下限保 1，避免配置为 0 时 drainTo 取不到数据
    private int batchSize() {
        return Math.max(1, properties.getBatchSize());
    }

    @PreDestroy
    void stop() {
        running = false;
        if (writer != null) {
            writer.interrupt();
        }
        // 停机前把残留写完
        while (drainAndFlush() > 0) {
            // 循环直到队列排空
        }
        long d = dropped.get();
        if (d > 0) {
            log.warn("token 明细本次运行累计丢弃 {} 条（队列满）", d);
        }
    }

    // 按间隔告警丢弃，避免刷屏
    private void warnDrop(long total) {
        long now = System.currentTimeMillis();
        long last = lastDropWarnAtMs.get();
        if (now - last < properties.getDropWarnIntervalMs()) {
            return;
        }
        if (lastDropWarnAtMs.compareAndSet(last, now)) {
            log.warn("token 明细队列已满，累计丢弃 {} 条；如持续出现请上调 legal-ai.llm-usage.queue-capacity", total);
        }
    }

    // 按间隔告警孤儿明细，避免刷屏
    private void warnOrphan(long total) {
        long now = System.currentTimeMillis();
        long last = lastOrphanWarnAtMs.get();
        if (now - last < properties.getDropWarnIntervalMs()) {
            return;
        }
        if (lastOrphanWarnAtMs.compareAndSet(last, now)) {
            log.warn("案情分析 token 明细缺少 sessionId，累计 {} 条；检查 LlmUsageScope 是否在 run* 打开、并行任务是否 wrap", total);
        }
    }
}
