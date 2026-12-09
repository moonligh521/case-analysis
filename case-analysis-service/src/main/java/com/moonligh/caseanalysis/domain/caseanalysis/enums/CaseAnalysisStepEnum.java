package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 案情分析向导步骤。
 */
@Getter
public enum CaseAnalysisStepEnum {
    /** 同步案情 */
    SYNC(1, "同步案情"),
    /** 案情梳理 */
    ORGANIZE(2, "案情梳理"),
    /** 争议焦点 */
    DISPUTE(3, "争议焦点"),
    /** 法律意见成果 */
    RESULT(4, "法律意见");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, CaseAnalysisStepEnum> BY_CODE;

    static {
        // 构建不可变索引表
        Map<Integer, CaseAnalysisStepEnum> map = new HashMap<>();
        // 遍历全部枚举常量
        for (CaseAnalysisStepEnum e : values()) {
            // 以 code 为键放入
            map.put(e.code, e);
        }
        // 冻结映射
        BY_CODE = Collections.unmodifiableMap(map);
    }

    // 构造枚举
    CaseAnalysisStepEnum(Integer code, String desc) {
        // 写入数字码
        this.code = code;
        // 写入中文描述
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static CaseAnalysisStepEnum getByCode(Integer code) {
        // 空码直接返回空
        if (code == null) {
            // 明确空输入
            return null;
        }
        // 从索引表取值
        return BY_CODE.get(code);
    }
}
