package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 案情分析成果 Tab 标识。
 */
@Getter
public enum CaseAnalysisResultTabEnum {
    /** 裁判预测 */
    JUDGMENT(1, "judgment", "裁判预测"),
    /** 法律适用 */
    LAW(2, "law", "法律适用"),
    /** 法律意见 */
    OPINION(3, "opinion", "法律意见"),
    /** 证据清单 */
    EVIDENCE(4, "evidence", "证据清单"),
    /** 延展分析 */
    EXTEND(5, "extend", "延展分析");

    /** 对外数字码 */
    private final Integer code;
    /** 前端 Tab 键 */
    private final String tab;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, CaseAnalysisResultTabEnum> BY_CODE;
    /** tab 字符串 → 枚举索引 */
    private static final Map<String, CaseAnalysisResultTabEnum> BY_TAB;

    static {
        // 构建 code 索引表
        Map<Integer, CaseAnalysisResultTabEnum> codeMap = new HashMap<>();
        // 构建 tab 索引表
        Map<String, CaseAnalysisResultTabEnum> tabMap = new HashMap<>();
        // 遍历全部枚举常量
        for (CaseAnalysisResultTabEnum e : values()) {
            // 以 code 为键放入
            codeMap.put(e.code, e);
            // 以 tab 为键放入
            tabMap.put(e.tab, e);
        }
        // 冻结 code 映射
        BY_CODE = Collections.unmodifiableMap(codeMap);
        // 冻结 tab 映射
        BY_TAB = Collections.unmodifiableMap(tabMap);
    }

    // 构造枚举
    CaseAnalysisResultTabEnum(Integer code, String tab, String desc) {
        // 写入数字码
        this.code = code;
        // 写入 Tab 键
        this.tab = tab;
        // 写入中文描述
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static CaseAnalysisResultTabEnum getByCode(Integer code) {
        // 空码直接返回空
        if (code == null) {
            // 明确空输入
            return null;
        }
        // 从 code 索引表取值
        return BY_CODE.get(code);
    }

    // 按 Tab 键解析；未知返回 null
    public static CaseAnalysisResultTabEnum getByTab(String tab) {
        // 空键直接返回空
        if (tab == null || tab.isBlank()) {
            // 明确空输入
            return null;
        }
        // 从 tab 索引表取值
        return BY_TAB.get(tab.trim());
    }
}
