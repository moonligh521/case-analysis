package com.moonligh.caseanalysis.infra.caprompt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

public final class PromptTemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-z][a-z0-9_]*)}}");

    private PromptTemplateRenderer() {}

    public static String render(String template, Map<String, String> vars, Collection<String> allowedKeys) {
        if (!StringUtils.hasText(template)) {
            return "";
        }
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String key = m.group(1);
            if (allowedKeys != null && !allowedKeys.isEmpty() && !allowedKeys.contains(key)) {
                throw new IllegalArgumentException("未声明的模板变量: " + key);
            }
            String val = vars == null || vars.get(key) == null ? "" : vars.get(key);
            m.appendReplacement(sb, Matcher.quoteReplacement(val));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static String sha256Hex(String system, String user) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((system == null ? "" : system).getBytes(StandardCharsets.UTF_8));
            md.update((byte) '\0');
            md.update((user == null ? "" : user).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }
}
