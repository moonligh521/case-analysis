package com.moonligh.caseanalysis.service.caseanalysis.contract;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisJsonSupport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03Deadline;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03NarrativeOutputRepair;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03RecoverableException;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * LLM 出参 JSON 门禁：提取 → 修复补全 → 业务纠正 → Schema 校验；未通过时可重调模型直至成功或达上限。
 */
@Component
@RequiredArgsConstructor
public class CaseAnalysisLlmJsonGate {

    /** 本地修复轮数（转义引号、补闭合等） */
    private static final int MAX_LOCAL_REPAIR_ROUNDS = 3;

    /** 默认 LLM 重试次数（含首次） */
    public static final int DEFAULT_LLM_ATTEMPTS = 2;

    private static final String JSON_RETRY_HINT =
            """

            【JSON格式重试】上次输出未通过校验：%s
            请只输出一个合法 JSON 对象；字符串内英文双引号须转义为 \\";
            禁止在 facts 等字段写「OCR截断」类说明；条款编号直接写 3.1条，勿加未转义引号。""";

    private final ObjectMapper objectMapper;
    private final CaseAnalysisSchemaValidator schemaValidator;

    /** 提取 + 修复 + 校验；postProcess 做节点特有的类型纠正（如 string→array）。 */
    public String parseAndValidate(
            String nodeCode, String raw, Map<String, Object> schema, JsonPostProcessor postProcess)
            throws Exception {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalStateException("节点 " + nodeCode + " 模型返回为空");
        }
        String extracted = CaseAnalysisJsonSupport.extractJsonObject(raw);
        Exception last = null;
        String current = extracted;
        for (int round = 1; round <= MAX_LOCAL_REPAIR_ROUNDS; round++) {
            try {
                current = CaseAnalysisJsonSupport.ensureJacksonParseable(objectMapper, current);
                if (postProcess != null) {
                    current = postProcess.apply(current);
                }
                schemaValidator.validate(nodeCode, current, schema);
                if (round > 1) {
                    CaseAnalysisInvocationLog.stage(
                            nodeCode, "JSON本地修复通过", "round=" + round);
                }
                return current;
            } catch (Exception e) {
                last = e;
                String repaired = CaseAnalysisJsonSupport.repairUnescapedInnerQuotes(current);
                if (repaired.equals(current)) {
                    break;
                }
                CaseAnalysisInvocationLog.stage(
                        nodeCode,
                        "JSON本地修复",
                        "round=" + round + " reason=" + CaseAnalysisInvocationLog.preview(e.getMessage()));
                current = repaired;
            }
        }
        throw new IllegalStateException(
                "节点 " + nodeCode + " 出参 JSON 校验未通过：" + (last == null ? "unknown" : last.getMessage()), last);
    }

    public String parseAndValidate(String nodeCode, String raw, Map<String, Object> schema) throws Exception {
        return parseAndValidate(nodeCode, raw, schema, j -> j);
    }

    /**
     * 调模型 → 门禁校验；失败则带提示重试，直到通过或耗尽次数。
     *
     * @param llmCall 接收当前 userPayload，返回模型原始文本
     */
    public String callUntilValidJson(
            String nodeCode,
            String initialPayload,
            Map<String, Object> schema,
            JsonPostProcessor postProcess,
            int maxLlmAttempts,
            Function<String, String> llmCall)
            throws Exception {
        if (maxLlmAttempts < 1) {
            throw new IllegalArgumentException("maxLlmAttempts 须 >= 1");
        }
        String payload = initialPayload;
        Exception last = null;
        for (int attempt = 1; attempt <= maxLlmAttempts; attempt++) {
            try {
                String raw = llmCall.apply(payload);
                return parseAndValidate(nodeCode, raw, schema, postProcess);
            } catch (Exception e) {
                last = e;
                if (attempt >= maxLlmAttempts) {
                    break;
                }
                CaseAnalysisInvocationLog.stage(
                        nodeCode,
                        "JSON校验失败重调模型",
                        "attempt=" + attempt + "/" + maxLlmAttempts + " reason="
                                + CaseAnalysisInvocationLog.preview(e.getMessage()));
                payload = buildRetryPayload(initialPayload, shortReason(e));
            }
        }
        throw new IllegalStateException(
                "节点 " + nodeCode + " 在 " + maxLlmAttempts + " 次调用后仍未产出合法 JSON："
                        + (last == null ? "unknown" : last.getMessage()),
                last);
    }

    public String callUntilValidJson(
            String nodeCode,
            String initialPayload,
            Map<String, Object> schema,
            JsonPostProcessor postProcess,
            java.util.function.Supplier<String> llmCall)
            throws Exception {
        return callUntilValidJson(
                nodeCode,
                initialPayload,
                schema,
                postProcess,
                DEFAULT_LLM_ATTEMPTS,
                ignored -> llmCall.get());
    }

    /**
     * P03 v2 叙述门禁：本地修复优先；仅核心字段缺失才第二次调用；不因 paymentPhases 重试。
     */
    public String callP03Narrative(
            String initialPayload,
            Map<String, Object> schema,
            P03Deadline deadline,
            int maxAttempts,
            P03NarrativeOutputRepair repair,
            java.util.function.Function<String, String> llmCall) throws Exception {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts 须 >= 1");
        }
        String payload = initialPayload;
        Exception last = null;
        String bestEffortWithCore = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                if (attempt > 1 && !deadline.hasAtLeast(java.time.Duration.ofSeconds(5))) {
                    if (StringUtils.hasText(bestEffortWithCore)) {
                        CaseAnalysisInvocationLog.stage(
                                "P03", "预算不足沿用首轮核心叙述", "skip-retry keep-core-fields");
                        return bestEffortWithCore;
                    }
                    throw new P03RecoverableException("P03_TOTAL_TIMEOUT", "P03 剩余预算不足，无法重试");
                }
                String raw = llmCall.apply(payload);
                String repaired = repair.repair(raw);
                if (!repair.hasCoreNarrativeFields(repaired)) {
                    throw new IllegalStateException("P03 缺少核心叙述字段");
                }
                bestEffortWithCore = repaired;
                try {
                    return parseAndValidate("P03", repaired, schema, j -> j);
                } catch (Exception schemaEx) {
                    if (isPaymentPlanSchemaNoise(schemaEx.getMessage())) {
                        CaseAnalysisInvocationLog.stage(
                                "P03", "付款计划schema忽略", "v2 付款计划由账本负责，不因 schema 重调模型");
                        return repaired;
                    }
                    throw schemaEx;
                }
            } catch (ModelCallTimeoutException e) {
                // 不得包装成 P03_JSON_INVALID：外层 OrganizeStage 按 LLM 超时走 ledger fallback。
                throw e;
            } catch (P03RecoverableException e) {
                throw e;
            } catch (Exception e) {
                last = e;
                if (attempt >= maxAttempts) {
                    break;
                }
                CaseAnalysisInvocationLog.stage(
                        "P03",
                        "叙述JSON重试",
                        "attempt=" + attempt + "/" + maxAttempts + " reason="
                                + CaseAnalysisInvocationLog.preview(e.getMessage()));
                payload = buildRetryPayload(initialPayload, shortReason(e));
            }
        }
        if (StringUtils.hasText(bestEffortWithCore)) {
            CaseAnalysisInvocationLog.stage(
                    "P03", "重试耗尽沿用核心叙述", "accept best-effort core narrative");
            return bestEffortWithCore;
        }
        throw new P03RecoverableException(
                "P03_JSON_INVALID",
                "P03 在 " + maxAttempts + " 次调用后仍未产出合法叙述 JSON："
                        + (last == null ? "unknown" : last.getMessage()),
                last);
    }

    private static boolean isPaymentPlanSchemaNoise(String message) {
        if (!StringUtils.hasText(message)) {
            return false;
        }
        return message.contains("paymentPhases")
                || message.contains("P03_PAYMENT")
                || message.contains("PAYMENT_PHASE");
    }

    private static String shortReason(Exception e) {
        if (e == null || !StringUtils.hasText(e.getMessage())) {
            return "JSON 不合法";
        }
        String msg = e.getMessage().trim();
        if (msg.length() <= 160) {
            return msg;
        }
        return msg.substring(0, 160) + "…";
    }

    /**
     * 重试不应比首轮更大。移除可重新检索的命中与 OCR 摘要，保留事实、付款计划、争点和规则。
     * 若历史 payload 不是 JSON，则回退为原载荷加短提示。
     */
    private String buildRetryPayload(String initialPayload, String reason) {
        String hint = JSON_RETRY_HINT.formatted(reason);
        try {
            int start = initialPayload.indexOf('{');
            if (start < 0) return initialPayload + hint;
            JsonNode parsed = objectMapper.readTree(initialPayload.substring(start));
            if (!(parsed instanceof ObjectNode root)) return initialPayload + hint;
            root.remove("retrieval");
            root.remove("attachmentOcrDigest");
            root.put("retryInstruction", "仅修复 JSON 和缺失字段；保留输入中的关键事实，不重新叙述材料。");
            return initialPayload.substring(0, start) + objectMapper.writeValueAsString(root) + hint;
        } catch (Exception ignored) {
            return initialPayload + hint;
        }
    }
}
