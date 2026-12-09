package com.moonligh.caseanalysis.infra.llmusage;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

/**
 * 业务归因 ThreadLocal。案情分析与材料上传在入口 {@link #runWith} 打开，
 * 线程池任务必须经 {@link #wrap} 传播——默认线程池不继承 ThreadLocal。
 */
public final class LlmUsageScope {

    private static final ThreadLocal<LlmUsageAttribution> HOLDER = new ThreadLocal<>();

    private LlmUsageScope() {
    }

    public static LlmUsageAttribution current() {
        LlmUsageAttribution a = HOLDER.get();
        return a == null ? new LlmUsageAttribution(null, null) : a;
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static <T> T runWith(LlmUsageAttribution attribution, Supplier<T> body) {
        LlmUsageAttribution previous = HOLDER.get();
        if (attribution == null) {
            return body.get();
        }
        HOLDER.set(attribution);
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

    public static void runWith(LlmUsageAttribution attribution, Runnable body) {
        runWith(attribution, () -> {
            body.run();
            return null;
        });
    }

    /** 捕获当前归因，在执行线程恢复。未包装则子线程读到空归因。 */
    public static Runnable wrap(Runnable task) {
        LlmUsageAttribution captured = current();
        return () -> runWith(captured, task);
    }

    public static <T> Callable<T> wrap(Callable<T> task) {
        LlmUsageAttribution captured = current();
        return () -> {
            LlmUsageAttribution previous = HOLDER.get();
            HOLDER.set(captured);
            try {
                return task.call();
            } finally {
                if (previous == null) {
                    HOLDER.remove();
                } else {
                    HOLDER.set(previous);
                }
            }
        };
    }
}
