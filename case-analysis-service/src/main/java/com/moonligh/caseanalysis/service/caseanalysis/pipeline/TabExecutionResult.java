package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

/** 单 Tab 执行结果：供 resultsMeta 与 nodeRuns 一致投影。 */
public record TabExecutionResult(
        String failurePhase,
        String outcome,
        String errorMessage,
        boolean hasPayload) {

    public static final String MODEL_OK = "MODEL_OK";
    public static final String MODEL_RETRY_OK = "MODEL_RETRY_OK";
    public static final String RULE_BASED_OK = "RULE_BASED_OK";
    public static final String FALLBACK_OK = "FALLBACK_OK";
    public static final String TECHNICAL_FAILURE = "TECHNICAL_FAILURE";
    /** 模型空响应/超时后的安全降级：技术可完成，业务不可发布。 */
    public static final String DEGRADED = "DEGRADED";

    public static TabExecutionResult succeeded() {
        return new TabExecutionResult("HANDLER", MODEL_OK, null, true);
    }

    public static TabExecutionResult modelRetrySucceeded() {
        return new TabExecutionResult("MODEL_OUTPUT", MODEL_RETRY_OK, null, true);
    }

    public static TabExecutionResult ruleBased(String phase, String message) {
        return new TabExecutionResult(phase, RULE_BASED_OK, message, true);
    }

    public static TabExecutionResult degraded(String phase, String message) {
        return new TabExecutionResult(phase, DEGRADED, message, true);
    }

    public static TabExecutionResult fallback(String phase, String message) {
        return new TabExecutionResult(phase, FALLBACK_OK, message, true);
    }

    public static TabExecutionResult failed(String phase, String message) {
        return new TabExecutionResult(phase, TECHNICAL_FAILURE, message, false);
    }
}
