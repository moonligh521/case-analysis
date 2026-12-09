package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 评测记录中 AI 打分状态（数字码）。
 */
@Getter
public enum CaseAnalysisEvalAiStatusEnum {
    /** 待评测 */
    PENDING(0, "待评测"),
    /** 已完成 */
    DONE(1, "已完成"),
    /** 失败 */
    FAILED(2, "失败"),
    /** 跳过 */
    SKIPPED(3, "跳过");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    private static final Map<Integer, CaseAnalysisEvalAiStatusEnum> BY_CODE;

    static {
        Map<Integer, CaseAnalysisEvalAiStatusEnum> map = new HashMap<>();
        for (CaseAnalysisEvalAiStatusEnum e : values()) {
            map.put(e.code, e);
        }
        BY_CODE = Collections.unmodifiableMap(map);
    }

    CaseAnalysisEvalAiStatusEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /** 按数字码解析；未知返回 null */
    public static CaseAnalysisEvalAiStatusEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        return BY_CODE.get(code);
    }
}
