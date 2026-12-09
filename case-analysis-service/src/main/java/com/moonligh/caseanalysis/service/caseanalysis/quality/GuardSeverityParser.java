package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.Locale;

/**
 * Parses LLM guard prefixes conservatively. An unrecognised issue is never
 * allowed to downgrade an explicit blocking message to a warning.
 */
public final class GuardSeverityParser {

    private GuardSeverityParser() {}

    public static String resolve(String declared, String message) {
        String parsed = parseMessage(message);
        String normalizedDeclared = normalize(declared);
        if (rank(parsed) > rank(normalizedDeclared)) {
            return parsed;
        }
        if (rank(normalizedDeclared) > 0) {
            return normalizedDeclared;
        }
        // Guard output with no trustworthy severity is fail-closed.
        return "BLOCK";
    }

    public static String parseMessage(String message) {
        String value = message == null ? "" : message.trim().toUpperCase(Locale.ROOT);
        if (startsWith(value, "BLOCK") || containsBlockingLanguage(value)) return "BLOCK";
        if (startsWith(value, "PATCH")) return "PATCH";
        if (startsWith(value, "WARN")) return "WARN";
        return "";
    }

    private static boolean startsWith(String value, String token) {
        if (!value.startsWith(token)) return false;
        if (value.length() == token.length()) return true;
        char next = value.charAt(token.length());
        return next == ':' || next == '：' || next == '｜' || next == '|' || next == ']' || next == '】'
                || Character.isWhitespace(next);
    }

    private static boolean containsBlockingLanguage(String value) {
        return value.contains("阻断") || value.contains("硬失败") || value.contains("不得放行")
                || value.contains("未命中引用") || value.contains("虚构引用");
    }

    private static String normalize(String declared) {
        if (declared == null) return "";
        String value = declared.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "BLOCK", "PATCH", "WARN" -> value;
            default -> "";
        };
    }

    private static int rank(String severity) {
        return switch (severity) {
            case "BLOCK" -> 3;
            case "PATCH" -> 2;
            case "WARN" -> 1;
            default -> 0;
        };
    }
}
