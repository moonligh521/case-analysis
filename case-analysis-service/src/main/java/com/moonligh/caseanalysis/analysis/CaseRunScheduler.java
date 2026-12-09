package com.moonligh.caseanalysis.analysis;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 节点运行调度：原子领取、续租、完成与僵尸回收。P06–P10 可并行。
 */
public interface CaseRunScheduler {

    String enqueue(NodeRunCommand command);

    boolean claim(String runId, Duration lease);

    void heartbeat(String runId);

    void complete(String runId, RunOutcome outcome);

    int recoverExpiredRuns();

    Optional<CaseNodeRun> findByRunId(String runId);

    List<CaseNodeRun> findBySession(String sessionId);
}
