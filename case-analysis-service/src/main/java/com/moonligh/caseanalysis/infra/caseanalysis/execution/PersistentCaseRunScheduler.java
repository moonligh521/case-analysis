package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.CaseRunScheduler;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.analysis.RunOutcome;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** MySQL 租约调度：原子领取、心跳、完成与僵尸回收。 */
public class PersistentCaseRunScheduler implements CaseRunScheduler {

    private final JdbcExecutionFactRepository repository;

    public PersistentCaseRunScheduler(JdbcExecutionFactRepository repository) {
        this.repository = repository;
    }

    @Override
    public String enqueue(NodeRunCommand command) {
        return repository.ensureRun(command);
    }

    @Override
    public boolean claim(String runId, Duration lease) {
        return repository.claim(runId, lease);
    }

    @Override
    public void heartbeat(String runId) {
        repository.heartbeat(runId);
    }

    @Override
    public void complete(String runId, RunOutcome outcome) {
        repository.complete(runId, outcome);
    }

    @Override
    public int recoverExpiredRuns() {
        return repository.recoverExpiredRuns();
    }

    @Override
    public Optional<CaseNodeRun> findByRunId(String runId) {
        return repository.findByRunId(runId);
    }

    @Override
    public List<CaseNodeRun> findBySession(String sessionId) {
        return repository.findBySession(sessionId);
    }
}
