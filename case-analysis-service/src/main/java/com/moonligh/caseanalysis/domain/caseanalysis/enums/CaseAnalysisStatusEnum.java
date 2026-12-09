package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * 案情分析会话状态。
 */
@Getter
public enum CaseAnalysisStatusEnum {
    /** 就绪，可发起下一步 */
    READY(1, "就绪"),
    /** 分析进行中 */
    RUNNING(2, "进行中"),
    /** 最近一步失败 */
    FAILED(3, "失败"),
    /** 全流程完成 */
    DONE(4, "完成");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, CaseAnalysisStatusEnum> BY_CODE;

    static {
        // 构建不可变索引表
        Map<Integer, CaseAnalysisStatusEnum> map = new HashMap<>();
        // 遍历全部枚举常量
        for (CaseAnalysisStatusEnum e : values()) {
            // 以 code 为键放入
            map.put(e.code, e);
        }
        // 冻结映射
        BY_CODE = Collections.unmodifiableMap(map);
    }

    // 构造枚举
    CaseAnalysisStatusEnum(Integer code, String desc) {
        // 写入数字码
        this.code = code;
        // 写入中文描述
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static CaseAnalysisStatusEnum getByCode(Integer code) {
        // 空码直接返回空
        if (code == null) {
            // 明确空输入
            return null;
        }
        // 从索引表取值
        return BY_CODE.get(code);
    }
}
