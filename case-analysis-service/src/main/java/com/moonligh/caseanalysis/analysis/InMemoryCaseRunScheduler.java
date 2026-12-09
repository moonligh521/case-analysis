package com.moonligh.caseanalysis.analysis;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内节点运行表。生产可换成 DB 原子 UPDATE；旧会话仍读快照。
 */
public final class InMemoryCaseRunScheduler implements CaseRunScheduler {

    private final Clock clock;
    private final Duration defaultLease;
    private final ConcurrentHashMap<String, CaseNodeRun> runs = new ConcurrentHashMap<>();

    public InMemoryCaseRunScheduler() {
        this(Clock.systemUTC(), Duration.ofMinutes(20));
    }

    public InMemoryCaseRunScheduler(Clock clock, Duration defaultLease) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.defaultLease = defaultLease == null || defaultLease.isZero() || defaultLease.isNegative()
                ? Duration.ofMinutes(20)
                : defaultLease;
    }

    @Override
    public String enqueue(NodeRunCommand command) {
        Objects.requireNonNull(command, "command");
        synchronized (this) {
            Instant now = clock.instant();
            Optional<CaseNodeRun> activeSame = active(command.sessionId(), command.nodeCode(), command.targetRef()).stream()
                    .filter(run -> Objects.equals(run.inputRevision(), command.inputRevision()))
                    .findFirst();
            if (activeSame.isPresent()) {
                return activeSame.get().runId();
            }
            for (CaseNodeRun old : active(command.sessionId(), command.nodeCode(), command.targetRef())) {
                runs.put(old.runId(), old.withStatus(CaseNodeRun.SUPERSEDED, now));
            }
            String runId = UUID.randomUUID().toString().replace("-", "");
            CaseNodeRun created = new CaseNodeRun(
                    runId,
                    command.sessionId(),
                    command.parentRunId(),
                    command.nodeCode(),
                    command.targetType(),
                    command.targetRef(),
                    command.inputRevision(),
                    CaseNodeRun.QUEUED,
                    1,
                    now.plus(defaultLease),
                    null,
                    null,
                    null,
                    null,
                    null,
                    Map.of());
            runs.put(runId, created);
            return runId;
        }
    }

    @Override
    public boolean claim(String runId, Duration lease) {
        synchronized (this) {
            CaseNodeRun current = runs.get(runId);
            if (current == null || !CaseNodeRun.QUEUED.equals(current.status())) {
                return false;
            }
            Instant now = clock.instant();
            Duration used = lease == null || lease.isZero() || lease.isNegative() ? defaultLease : lease;
            CaseNodeRun running = current.withStatus(CaseNodeRun.RUNNING, now).withLease(now.plus(used));
            runs.put(runId, running);
            return true;
        }
    }

    @Override
    public void heartbeat(String runId) {
        synchronized (this) {
            CaseNodeRun current = runs.get(runId);
            if (current == null || !CaseNodeRun.RUNNING.equals(current.status())) {
                return;
            }
            runs.put(runId, current.withLease(clock.instant().plus(defaultLease)));
        }
    }

    @Override
    public void complete(String runId, RunOutcome outcome) {
        synchronized (this) {
            CaseNodeRun current = runs.get(runId);
            if (current == null || !current.active()) {
                return;
            }
            Instant now = clock.instant();
            long elapsed = 0L;
            if (current.startedAt() != null) {
                elapsed = Math.max(0L, now.toEpochMilli() - current.startedAt().toEpochMilli());
            }
            runs.put(runId, current.withOutcome(outcome, now, elapsed));
        }
    }

    @Override
    public int recoverExpiredRuns() {
        synchronized (this) {
            Instant now = clock.instant();
            int count = 0;
            for (CaseNodeRun run : List.copyOf(runs.values())) {
                if (!run.active() || run.leaseExpireAt() == null || run.leaseExpireAt().isAfter(now)) {
                    continue;
                }
                runs.put(run.runId(), run.withStatus(CaseNodeRun.FAILED_STALE, now));
                count++;
            }
            return count;
        }
    }

    @Override
    public Optional<CaseNodeRun> findByRunId(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(runs.get(runId));
    }

    @Override
    public List<CaseNodeRun> findBySession(String sessionId) {
        List<CaseNodeRun> out = new ArrayList<>();
        runs.forEach((id, run) -> {
            if (Objects.equals(sessionId, run.sessionId())) {
                out.add(run);
            }
        });
        return List.copyOf(out);
    }

    private List<CaseNodeRun> active(String sessionId, String nodeCode, String targetRef) {
        List<CaseNodeRun> out = new ArrayList<>();
        runs.forEach((id, run) -> {
            if (run.active()
                    && Objects.equals(sessionId, run.sessionId())
                    && Objects.equals(nodeCode, run.nodeCode())
                    && Objects.equals(targetRef, run.targetRef())) {
                out.add(run);
            }
        });
        return out;
    }
}
