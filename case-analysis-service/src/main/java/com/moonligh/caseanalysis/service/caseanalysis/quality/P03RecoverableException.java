package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** P03 可恢复失败：应走规则降级而非整步失败。 */
public class P03RecoverableException extends RuntimeException {

    private final String failureCode;

    public P03RecoverableException(String failureCode, String message) {
        super(message);
        this.failureCode = failureCode;
    }

    public P03RecoverableException(String failureCode, String message, Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
    }

    public String failureCode() {
        return failureCode;
    }
}
