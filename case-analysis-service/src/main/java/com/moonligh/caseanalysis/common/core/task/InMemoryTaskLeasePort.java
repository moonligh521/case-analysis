package com.moonligh.caseanalysis.common.core.task;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryTaskLeasePort implements TaskLeasePort {

    private final ConcurrentHashMap<String, Lease> leases = new ConcurrentHashMap<>();

    @Override
    public boolean claim(String taskId, Duration lease) {
        long now = System.currentTimeMillis();
        Lease next = new Lease(expireAt(now, lease), lease);
        Lease current = leases.get(taskId);
        if (current != null && current.expireAtMs() > now) {
            return false;
        }
        leases.put(taskId, next);
        return true;
    }

    @Override
    public void heartbeat(String taskId) {
        Lease current = leases.get(taskId);
        if (current == null) {
            return;
        }
        heartbeat(taskId, current.lease());
    }

    @Override
    public void heartbeat(String taskId, Duration lease) {
        if (!leases.containsKey(taskId)) {
            return;
        }
        leases.put(taskId, new Lease(expireAt(System.currentTimeMillis(), lease), lease));
    }

    @Override
    public void complete(String taskId) {
        leases.remove(taskId);
    }

    @Override
    public int recoverExpired() {
        long now = System.currentTimeMillis();
        List<String> expired = new ArrayList<>();
        leases.forEach((id, lease) -> {
            if (lease.expireAtMs() <= now) {
                expired.add(id);
            }
        });
        expired.forEach(leases::remove);
        return expired.size();
    }

    private static long expireAt(long now, Duration lease) {
        Duration safe = lease == null || lease.isNegative() || lease.isZero() ? Duration.ofMinutes(20) : lease;
        return now + safe.toMillis();
    }

    private record Lease(long expireAtMs, Duration lease) {}
}
