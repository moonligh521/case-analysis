package com.moonligh.caseanalysis.service.caseanalysis.agent;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 最终 LLM 调用前的统一预算门禁。
 *
 * <p>上下文编译器只能约束业务 JSON；这里额外计入 system prompt、输出 schema、工具定义的
 * 保守开销和模型输出预留，避免“JSON 未超限、最终请求超限”。中文按接近一字一 token 的
 * 保守口径估算；供应商暴露 tokenizer 后可替换 {@link #estimateTokens(String)} 实现。</p>
 */
@Component
public class CaseAnalysisPromptBudgetGuard {

    public static final int HARD_LIMIT = 9_000;
    public static final int OUTPUT_RESERVE = 1_000;
    private static final int TOOL_RESERVE_PER_TOOL = 300;

    public Decision check(String nodeCode, String systemPrompt, String outputSchema,
            String userPayload, int toolCount, boolean retry) {
        int system = estimateTokens(systemPrompt);
        int schema = estimateTokens(outputSchema);
        int user = estimateTokens(userPayload);
        int tools = Math.max(0, toolCount) * TOOL_RESERVE_PER_TOOL;
        int retryReserve = retry ? 180 : 0;
        int total = system + schema + user + tools + retryReserve + OUTPUT_RESERVE;
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("node", nodeCode);
        detail.put("hardLimit", HARD_LIMIT);
        detail.put("systemTokens", system);
        detail.put("schemaTokens", schema);
        detail.put("toolTokens", tools);
        detail.put("userTokens", user);
        detail.put("retryTokens", retryReserve);
        detail.put("reservedOutputTokens", OUTPUT_RESERVE);
        detail.put("totalTokens", total);
        detail.put("approved", total <= HARD_LIMIT);
        return new Decision(total <= HARD_LIMIT, detail);
    }

    /** 保守近似：CJK 字符按 1 token，ASCII 连续文本约 4 字符 1 token。 */
    static int estimateTokens(String text) {
        if (!StringUtils.hasText(text)) return 0;
        int tokens = 0;
        int asciiRun = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= 0x7f) {
                asciiRun++;
            } else {
                tokens += (asciiRun + 3) / 4;
                asciiRun = 0;
                tokens++;
            }
        }
        return tokens + (asciiRun + 3) / 4;
    }

    public record Decision(boolean approved, Map<String, Object> detail) {}
}
