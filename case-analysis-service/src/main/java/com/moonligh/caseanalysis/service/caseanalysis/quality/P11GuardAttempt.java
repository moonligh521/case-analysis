package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;

/**
 * P11 空返回重试策略：传输失败重试一次，两次仍空则确定性回退，不把成果标成 RESULT fail。
 */
public final class P11GuardAttempt {

    public static final String FALLBACK_MODE = "DETERMINISTIC_FALLBACK";
    public static final int MAX_ATTEMPTS = 2;

    private P11GuardAttempt() {}

    public record Decision(boolean retry, boolean fallback, boolean resultFail) {}

    record Outcome(String mode, boolean resultFail, CaseGuardResult seed, int emptyResponses) {}

    public static Decision onTransport(Throwable error, int attempt) {
        if (!P11TransportFailure.matches(error)) {
            return new Decision(false, true, false);
        }
        if (attempt >= MAX_ATTEMPTS) {
            return new Decision(false, true, false);
        }
        return new Decision(true, false, false);
    }

    /** Package-visible loop simulation for tests; does not invoke ResultComposite. */
    static Outcome resolve(Throwable... attemptErrors) {
        int empty = 0;
        int attempts = 0;
        for (Throwable error : attemptErrors) {
            attempts++;
            if (error == null) {
                return new Outcome(attempts == 1 ? "MODEL" : "MODEL_RETRY", false, null, empty);
            }
            Decision decision = onTransport(error, attempts);
            if (decision.resultFail()) {
                return new Outcome("RESULT_FAIL", true, null, empty);
            }
            empty++;
            if (decision.fallback()) {
                return new Outcome(FALLBACK_MODE, false, DeterministicQualityAudit.emptySeed(), empty);
            }
        }
        return new Outcome(FALLBACK_MODE, false, DeterministicQualityAudit.emptySeed(), empty);
    }
}
