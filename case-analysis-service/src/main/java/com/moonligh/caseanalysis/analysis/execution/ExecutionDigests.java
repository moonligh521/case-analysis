package com.moonligh.caseanalysis.analysis.execution;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.util.StringUtils;

/** 载荷只存 digest；正文不进常规日志。 */
public final class ExecutionDigests {

    private ExecutionDigests() {}

    public static String sha256Hex(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    public static String sha256Hex(Object value) {
        return value == null ? null : sha256Hex(String.valueOf(value));
    }
}
