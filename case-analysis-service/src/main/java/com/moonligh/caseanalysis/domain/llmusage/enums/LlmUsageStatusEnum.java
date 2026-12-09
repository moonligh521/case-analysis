package com.moonligh.caseanalysis.domain.llmusage.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * token 记录状态。
 * <p>NO_USAGE 必须与 SUCCESS 区分：Spring AI 在 API 未返回 usage 时填 EmptyUsage（三个 0），
 * 若记成"成功 0 token"，账会静默偏小且无法察觉。</p>
 */
@Getter
public enum LlmUsageStatusEnum {
    /** 调用成功且拿到有效 usage */
    SUCCESS(1, "成功"),
    /** 调用抛异常 */
    FAILED(2, "失败"),
    /** 调用成功但模型未返回 usage */
    NO_USAGE(3, "无usage");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, LlmUsageStatusEnum> BY_CODE;

    static {
        Map<Integer, LlmUsageStatusEnum> map = new HashMap<>();
        for (LlmUsageStatusEnum e : values()) {
            map.put(e.code, e);
        }
        BY_CODE = Collections.unmodifiableMap(map);
    }

    LlmUsageStatusEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static LlmUsageStatusEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        return BY_CODE.get(code);
    }
}
