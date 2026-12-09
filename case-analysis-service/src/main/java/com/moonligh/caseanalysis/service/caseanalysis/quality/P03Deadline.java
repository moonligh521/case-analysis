package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.time.Duration;

/** P03 总时限预算；每次 LLM 调用前取 min(剩余, 调用上限)。 */
public final class P03Deadline {

    private final long deadlineNanos;
    private final long startedNanos;

    private P03Deadline(long deadlineNanos, long startedNanos) {
        this.deadlineNanos = deadlineNanos;
        this.startedNanos = startedNanos;
    }

    public static P03Deadline start(Duration total) {
        long now = System.nanoTime();
        return new P03Deadline(now + total.toNanos(), now);
    }

    public Duration remaining(Duration ceiling) {
        long left = deadlineNanos - System.nanoTime();
        if (left <= 0) {
            return Duration.ZERO;
        }
        Duration remain = Duration.ofNanos(left);
        return remain.compareTo(ceiling) < 0 ? remain : ceiling;
    }

    public boolean hasAtLeast(Duration duration) {
        return remaining(Duration.ofDays(1)).compareTo(duration) >= 0;
    }

    public boolean expired() {
        return System.nanoTime() >= deadlineNanos;
    }

    public long remainingBudgetMs() {
        long left = deadlineNanos - System.nanoTime();
        return Math.max(0, left / 1_000_000);
    }

    public long elapsedMs() {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }
}
