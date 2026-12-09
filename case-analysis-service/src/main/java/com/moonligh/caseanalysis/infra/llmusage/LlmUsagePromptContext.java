package com.moonligh.caseanalysis.infra.llmusage;

import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;

/**
 * 单次 LLM 调用的提示词追溯上下文，供 {@link LlmUsageAdvisor} 写入明细。
 */
public final class LlmUsagePromptContext {

    private static final ThreadLocal<PromptSnapshot> HOLDER = new ThreadLocal<>();

    private LlmUsagePromptContext() {}

    public static PromptSnapshot current() {
        return HOLDER.get();
    }

    public static void set(PromptSnapshot snapshot) {
        if (snapshot == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(snapshot);
        }
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static <T> T runWith(PromptSnapshot snapshot, java.util.function.Supplier<T> body) {
        PromptSnapshot previous = HOLDER.get();
        set(snapshot);
        try {
            return body.get();
        } finally {
            if (previous == null) {
                clear();
            } else {
                HOLDER.set(previous);
            }
        }
    }

    public static void runWith(PromptSnapshot snapshot, Runnable body) {
        runWith(snapshot, () -> {
            body.run();
            return null;
        });
    }
}
