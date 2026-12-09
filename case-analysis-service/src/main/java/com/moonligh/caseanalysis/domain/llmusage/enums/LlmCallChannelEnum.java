package com.moonligh.caseanalysis.domain.llmusage.enums;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;

/**
 * LLM 调用通道：决定 usage 的来源协议。
 */
@Getter
public enum LlmCallChannelEnum {
    /** 文本 Chat（OpenAI 兼容协议） */
    TEXT_CHAT(1, "文本Chat"),
    /** 多模态（DashScope 原生协议，OCR 与版面预检） */
    MULTIMODAL(2, "多模态"),
    /** 向量化 */
    EMBEDDING(3, "向量化");

    /** 对外数字码 */
    private final Integer code;
    /** 中文说明 */
    private final String desc;

    /** code → 枚举索引 */
    private static final Map<Integer, LlmCallChannelEnum> BY_CODE;

    static {
        Map<Integer, LlmCallChannelEnum> map = new HashMap<>();
        for (LlmCallChannelEnum e : values()) {
            map.put(e.code, e);
        }
        BY_CODE = Collections.unmodifiableMap(map);
    }

    LlmCallChannelEnum(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    // 按数字码解析；未知返回 null
    public static LlmCallChannelEnum getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        return BY_CODE.get(code);
    }
}
