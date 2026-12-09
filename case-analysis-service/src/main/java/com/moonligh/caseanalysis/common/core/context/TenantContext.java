package com.moonligh.caseanalysis.common.core.context;

import java.util.function.Supplier;

/**
 * 租户/请求上下文。由认证入口写入，线程池任务必须经 {@link #wrap} 传播。
 */
public final class TenantContext {

    private static final ThreadLocal<Snapshot> HOLDER = new ThreadLocal<>();

    public record Snapshot(String tenantId, String userId, String traceId, String bizType, String bizId) {
        public static Snapshot empty() {
            return new Snapshot(null, null, null, null, null);
        }
    }

    private TenantContext() {}

    public static Snapshot current() {
        Snapshot snapshot = HOLDER.get();
        return snapshot == null ? Snapshot.empty() : snapshot;
    }

    public static void open(Snapshot snapshot) {
        if (snapshot == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(snapshot);
        }
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static <T> T runWith(Snapshot snapshot, Supplier<T> body) {
        Snapshot previous = HOLDER.get();
        if (snapshot == null) {
            return body.get();
        }
        HOLDER.set(snapshot);
        try {
            return body.get();
        } finally {
            if (previous == null) {
                HOLDER.remove();
            } else {
                HOLDER.set(previous);
            }
        }
    }

    public static void runWith(Snapshot snapshot, Runnable body) {
        runWith(snapshot, () -> {
            body.run();
            return null;
        });
    }

    public static Runnable wrap(Snapshot snapshot, Runnable task) {
        return () -> runWith(snapshot, task);
    }

    public static Runnable wrap(Runnable task) {
        Snapshot captured = current();
        return wrap(captured, task);
    }
}
