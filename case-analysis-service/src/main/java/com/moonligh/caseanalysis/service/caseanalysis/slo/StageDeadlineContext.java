package com.moonligh.caseanalysis.service.caseanalysis.slo;

/** 当前线程绑定的 {@link StageDeadline}（供 LLM Runner 读取，禁止子调用另开预算）。 */
public final class StageDeadlineContext {

    private static final ThreadLocal<StageDeadline> TL = new ThreadLocal<>();

    private StageDeadlineContext() {}

    public static void bind(StageDeadline deadline) {
        if (deadline == null) {
            TL.remove();
        } else {
            TL.set(deadline);
        }
    }

    public static StageDeadline current() {
        return TL.get();
    }

    public static void clear() {
        TL.remove();
    }
}
