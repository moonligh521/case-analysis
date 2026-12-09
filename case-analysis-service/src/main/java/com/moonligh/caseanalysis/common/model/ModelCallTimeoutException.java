package com.moonligh.caseanalysis.common.model;

public class ModelCallTimeoutException extends RuntimeException {

    private final String nodeCode;
    private final long timeoutMs;
    private final String cancellationKey;

    public ModelCallTimeoutException(String nodeCode, long timeoutMs, String cancellationKey) {
        super("MODEL_CALL_TIMEOUT node=" + nodeCode + " timeoutMs=" + timeoutMs);
        this.nodeCode = nodeCode;
        this.timeoutMs = timeoutMs;
        this.cancellationKey = cancellationKey;
    }

    public String nodeCode() {
        return nodeCode;
    }

    public long timeoutMs() {
        return timeoutMs;
    }

    public String cancellationKey() {
        return cancellationKey;
    }
}
