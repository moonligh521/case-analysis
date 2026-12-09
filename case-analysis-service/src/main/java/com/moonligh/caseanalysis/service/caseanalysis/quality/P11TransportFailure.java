package com.moonligh.caseanalysis.service.caseanalysis.quality;

/**
 * P11 质检传输失败：空返回、非法 JSON、Schema 失败。不包含引用/付款等硬 Gate。
 */
public final class P11TransportFailure {

    private P11TransportFailure() {}

    public static boolean matches(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage() == null ? "" : current.getMessage();
            if (message.contains("模型返回为空")
                    || message.contains("不是合法 JSON")
                    || message.contains("未通过 Schema")
                    || message.contains("无法解析 JSON")
                    || message.contains("Schema 校验失败")
                    || message.contains("JSON 校验未通过")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
