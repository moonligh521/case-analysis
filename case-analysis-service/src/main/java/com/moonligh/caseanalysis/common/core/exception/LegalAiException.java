package com.moonligh.caseanalysis.common.core.exception;

/**
 * 公共能力统一异常。errorCode 供门面和 HTTP 映射使用，不能被模型输出覆盖。
 */
public class LegalAiException extends RuntimeException {

    private final String errorCode;

    public LegalAiException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public LegalAiException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
