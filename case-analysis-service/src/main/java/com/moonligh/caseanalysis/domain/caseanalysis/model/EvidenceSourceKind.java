package com.moonligh.caseanalysis.domain.caseanalysis.model;

/**
 * 依据来源枚举值：
 * <ul>
 *   <li>1 = 文件（材料/OCR）</li>
 *   <li>2 = AI分析</li>
 *   <li>3 = 法条检索</li>
 *   <li>4 = 案例检索</li>
 *   <li>5 = 用户录入（[用户陈述]）</li>
 * </ul>
 * 对用户展示用中文标签；禁止展示供应商名。
 */
public enum EvidenceSourceKind {
    FILE(1, "文件"),
    AI_ANALYSIS(2, "AI分析"),
    STATUTE_SEARCH(3, "法条检索"),
    CASE_SEARCH(4, "案例检索"),
    USER_INPUT(5, "用户录入");

    private final int code;
    private final String label;

    EvidenceSourceKind(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int code() {
        return code;
    }

    /** 存 JSON / FactBullet.sourceType 用的数字字符串 */
    public String codeString() {
        return String.valueOf(code);
    }

    public String label() {
        return label;
    }

    public static EvidenceSourceKind fromCode(int code) {
        for (EvidenceSourceKind k : values()) {
            if (k.code == code) {
                return k;
            }
        }
        return null;
    }

    public static EvidenceSourceKind fromCodeOrLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim();
        if (t.matches("[1-5]")) {
            return fromCode(Integer.parseInt(t));
        }
        for (EvidenceSourceKind k : values()) {
            if (k.label.equals(t) || k.name().equalsIgnoreCase(t)) {
                return k;
            }
        }
        // 兼容旧字符串口径
        if ("MATERIAL".equalsIgnoreCase(t)
                || "PROJECT".equalsIgnoreCase(t)
                || "FILE".equalsIgnoreCase(t)) {
            return FILE;
        }
        if ("USER".equalsIgnoreCase(t) || "USER_INPUT".equalsIgnoreCase(t) || "用户录入".equals(t)) {
            return USER_INPUT;
        }
        if ("INFERRED".equalsIgnoreCase(t) || "AI".equalsIgnoreCase(t) || "AI_ANALYSIS".equalsIgnoreCase(t)) {
            return AI_ANALYSIS;
        }
        if ("STATUTE".equalsIgnoreCase(t) || "LAW".equalsIgnoreCase(t) || "STATUTE_SEARCH".equalsIgnoreCase(t)) {
            return STATUTE_SEARCH;
        }
        if ("CASE".equalsIgnoreCase(t) || "PRECEDENT".equalsIgnoreCase(t) || "CASE_SEARCH".equalsIgnoreCase(t)) {
            return CASE_SEARCH;
        }
        return null;
    }
}
