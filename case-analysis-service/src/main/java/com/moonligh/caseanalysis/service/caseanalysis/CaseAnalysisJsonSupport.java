package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 案情分析 JSON 解析辅助：从模型原始输出中提取首个 JSON 对象字符串。
 */
public final class CaseAnalysisJsonSupport {

    /** 工具类禁实例化 */
    private CaseAnalysisJsonSupport() {
    }

    /**
     * 将指定字段若为数组则用中文分号拼成字符串，避免模型把 string 字段输出成数组导致反序列化失败。
     */
    public static String coerceArrayFieldsToJoinedString(ObjectMapper mapper, String json, String... fieldNames)
            throws Exception {
        // 解析为树
        JsonNode root = mapper.readTree(json);
        // 非对象则原样返回
        if (!(root instanceof ObjectNode objectNode)) {
            return json;
        }
        // 逐字段纠正
        for (String field : fieldNames) {
            // 取节点
            JsonNode node = objectNode.get(field);
            // 仅处理数组
            if (node != null && node.isArray()) {
                // 收集文本
                List<String> parts = new ArrayList<>();
                // 遍历数组元素
                for (JsonNode item : node) {
                    // 跳过空
                    if (item == null || item.isNull()) {
                        continue;
                    }
                    // 取文本
                    String text = item.asText("").trim();
                    // 非空加入
                    if (!text.isEmpty()) {
                        parts.add(text);
                    }
                }
                // 写回字符串
                objectNode.put(field, String.join("；", parts));
            }
        }
        // 序列化回字符串
        return mapper.writeValueAsString(objectNode);
    }

    /**
     * 将指定字段若为字符串则包成单元素数组，便于反序列化为 List&lt;String&gt;。
     */
    public static String coerceStringFieldsToArray(ObjectMapper mapper, String json, String... fieldNames)
            throws Exception {
        // 解析为树
        JsonNode root = mapper.readTree(json);
        // 非对象则原样返回
        if (!(root instanceof ObjectNode objectNode)) {
            return json;
        }
        // 逐字段纠正
        for (String field : fieldNames) {
            // 取节点
            JsonNode node = objectNode.get(field);
            // 仅处理纯字符串
            if (node != null && node.isTextual()) {
                // 新建数组
                ArrayNode arr = objectNode.putArray(field);
                // 非空白才放入
                String text = node.asText("").trim();
                if (!text.isEmpty()) {
                    arr.add(text);
                }
            }
        }
        // 序列化回字符串
        return mapper.writeValueAsString(objectNode);
    }

    /**
     * 将对象内某数组字段中的纯字符串元素包成 {field: text, ...extra}，兼容模型把对象数组写成字符串数组。
     */
    public static String wrapStringElementsAsObjects(
            ObjectMapper mapper,
            String json,
            String parentField,
            String arrayField,
            String textKey,
            Map<String, String> extraDefaults)
            throws Exception {
        // 解析根
        JsonNode root = mapper.readTree(json);
        // 非对象直接返回
        if (!(root instanceof ObjectNode objectRoot)) {
            return json;
        }
        // parentField 为空则在根对象上操作；否则取父节点
        JsonNode parent = (parentField == null || parentField.isBlank())
                ? objectRoot
                : objectRoot.get(parentField);
        // 父非对象则返回
        if (!(parent instanceof ObjectNode objectParent)) {
            return json;
        }
        // 取数组
        JsonNode arr = objectParent.get(arrayField);
        // 非数组返回
        if (arr == null || !arr.isArray()) {
            return json;
        }
        // 新数组
        ArrayNode rewritten = mapper.createArrayNode();
        // 遍历元素
        for (JsonNode item : arr) {
            // 字符串包对象
            if (item != null && item.isTextual()) {
                // 新建对象
                ObjectNode obj = mapper.createObjectNode();
                // 主字段
                obj.put(textKey, item.asText("").trim());
                // 附加默认
                if (extraDefaults != null) {
                    for (Map.Entry<String, String> e : extraDefaults.entrySet()) {
                        obj.put(e.getKey(), e.getValue());
                    }
                }
                // 加入
                rewritten.add(obj);
            } else if (item != null && !item.isNull()) {
                // 原样保留
                rewritten.add(item);
            }
        }
        // 写回
        objectParent.set(arrayField, rewritten);
        // 序列化
        return mapper.writeValueAsString(objectRoot);
    }

    /**
     * 从模型原始输出中提取首个 JSON 对象字符串：
     * 1. 去除 ```json / ``` 代码围栏；2. 按大括号配对取首个 {...}；3. 失败抛中文 IllegalStateException。
     */
    public static String extractJsonObject(String raw) {
        // 空输入直接抛中文异常
        if (raw == null || raw.isBlank()) {
            // 抛出明确异常
            throw new IllegalStateException("模型返回内容为空，无法解析 JSON");
        }
        // 去除代码围栏
        String text = stripCodeFence(raw);
        // 定位首个左大括号
        int start = text.indexOf('{');
        // 没有大括号抛异常
        if (start < 0) {
            // 抛出明确异常
            throw new IllegalStateException("模型返回内容未包含 JSON 对象：" + raw);
        }
        // 按大括号配对寻找结束位置（考虑字符串字面量与转义）
        int depth = 0;
        // 结束位置初值
        int end = -1;
        // 是否处于字符串字面量内
        boolean inString = false;
        // 上一字符是否为转义符
        boolean escape = false;
        // 遍历字符
        for (int i = start; i < text.length(); i++) {
            // 取当前字符
            char c = text.charAt(i);
            // 处理转义
            if (escape) {
                // 清除转义标记
                escape = false;
                // 继续下一字符
                continue;
            }
            // 反斜杠开启转义
            if (c == '\\') {
                // 标记转义
                escape = true;
                // 继续下一字符
                continue;
            }
            // 双引号切换字符串状态
            if (c == '"') {
                // 翻转字符串标记
                inString = !inString;
                // 继续下一字符
                continue;
            }
            // 字符串内忽略大括号
            if (inString) {
                // 继续下一字符
                continue;
            }
            // 左大括号深度加一
            if (c == '{') {
                // 深度加一
                depth++;
            } else if (c == '}') {
                // 右大括号深度减一
                depth--;
                // 配对完成记录结束位置
                if (depth == 0) {
                    // 记录结束位置
                    end = i;
                    // 跳出循环
                    break;
                }
            }
        }
        // 未配对：常见于输出被 max_tokens 截断；尝试抢救已完整的 disputes 元素
        if (end < 0) {
            String salvaged = salvageTruncatedDisputesJson(text.substring(start));
            if (salvaged != null) {
                return salvaged;
            }
            String fragment = text.substring(start);
            String repaired = repairUnescapedInnerQuotes(fragment);
            if (!repaired.equals(fragment)) {
                return extractJsonObject(repaired);
            }
            throw new IllegalStateException("模型返回内容 JSON 大括号不配对：" + raw);
        }
        // 返回首个 JSON 对象字符串
        return text.substring(start, end + 1);
    }

    /**
     * 尝试 Jackson 解析；失败时修复模型常犯的「字符串内未转义双引号」后再解析。
     * 典型：facts 里写 {@code OCR截断于"3.1条} 导致数组解析报错。
     */
    public static String ensureJacksonParseable(ObjectMapper mapper, String json) throws Exception {
        if (json == null || json.isBlank()) {
            return json;
        }
        try {
            mapper.readTree(json);
            return json;
        } catch (Exception first) {
            String repaired = repairUnescapedInnerQuotes(json);
            if (!repaired.equals(json)) {
                try {
                    mapper.readTree(repaired);
                    return repaired;
                } catch (Exception ignored) {
                    // fall through
                }
            }
            throw first;
        }
    }

    /**
     * 扫描 JSON 文本：若字符串字面量内的 {@code "} 后不是结构符（{@code , ] } :}），视为内容引号并转义。
     */
    public static String repairUnescapedInnerQuotes(String json) {
        if (json == null || json.isEmpty()) {
            return json == null ? "" : json;
        }
        StringBuilder out = new StringBuilder(json.length() + 16);
        boolean inString = false;
        boolean escape = false;
        int squareDepthInString = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escape) {
                out.append(c);
                escape = false;
                continue;
            }
            if (inString && c == '\\') {
                out.append(c);
                escape = true;
                continue;
            }
            if (c == '"') {
                if (inString && !isStringTerminator(json, i)) {
                    out.append('\\').append('"');
                    continue;
                }
                inString = !inString;
                if (!inString) {
                    squareDepthInString = 0;
                }
                out.append(c);
                continue;
            }
            if (inString && c == '[') {
                squareDepthInString++;
                out.append(c);
                continue;
            }
            if (inString && c == ']') {
                if (squareDepthInString > 0) {
                    squareDepthInString--;
                    out.append(c);
                    continue;
                }
                out.append('"');
                inString = false;
                squareDepthInString = 0;
            }
            out.append(c);
        }
        if (inString) {
            out.append('"');
        }
        return out.toString();
    }

    private static boolean isStringTerminator(String json, int quoteIndex) {
        int j = quoteIndex + 1;
        while (j < json.length()) {
            char c = json.charAt(j);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                j++;
                continue;
            }
            return c == ',' || c == ']' || c == '}' || c == ':';
        }
        return true;
    }

    /**
     * 抢救被截断的 {@code {"disputes":[{...},{...incomplete}} 形态：只保留已配对完整的 dispute 对象。
     * @return 可解析的 JSON，或无法抢救时返回 null
     */
    static String salvageTruncatedDisputesJson(String fromBrace) {
        if (fromBrace == null || fromBrace.isBlank()) {
            return null;
        }
        int disputesKey = indexOfIgnoreCase(fromBrace, "\"disputes\"");
        if (disputesKey < 0) {
            return null;
        }
        int arrStart = fromBrace.indexOf('[', disputesKey);
        if (arrStart < 0) {
            return null;
        }
        List<String> complete = new ArrayList<>();
        int i = arrStart + 1;
        boolean inString = false;
        boolean escape = false;
        while (i < fromBrace.length()) {
            // 跳过空白与逗号，寻找下一个对象起点
            while (i < fromBrace.length()) {
                char c = fromBrace.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == ',') {
                    i++;
                    continue;
                }
                break;
            }
            if (i >= fromBrace.length()) {
                break;
            }
            char c0 = fromBrace.charAt(i);
            if (c0 == ']') {
                break;
            }
            if (c0 != '{') {
                // 截断落在数组元素中途，停止
                break;
            }
            int objStart = i;
            int depth = 0;
            inString = false;
            escape = false;
            int objEnd = -1;
            for (; i < fromBrace.length(); i++) {
                char c = fromBrace.charAt(i);
                if (escape) {
                    escape = false;
                    continue;
                }
                if (c == '\\') {
                    escape = true;
                    continue;
                }
                if (c == '"') {
                    inString = !inString;
                    continue;
                }
                if (inString) {
                    continue;
                }
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        objEnd = i;
                        break;
                    }
                }
            }
            if (objEnd < 0) {
                // 截断落在字符串内：仅当尚无完整对象时强制闭合抢救（避免半截第 2 条混入）
                if (complete.isEmpty()) {
                    String repaired = repairIncompleteDisputeObject(fromBrace.substring(objStart));
                    if (repaired != null) {
                        complete.add(repaired);
                    }
                }
                break;
            }
            complete.add(fromBrace.substring(objStart, objEnd + 1));
            i = objEnd + 1;
        }
        if (complete.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(256 + complete.stream().mapToInt(String::length).sum());
        sb.append("{\"disputes\":[");
        for (int k = 0; k < complete.size(); k++) {
            if (k > 0) {
                sb.append(',');
            }
            sb.append(complete.get(k));
        }
        sb.append("]}");
        return sb.toString();
    }

    /**
     * 抢救未闭合的单个 dispute 对象：折叠 retrievalQuery/factBasis 死循环后强制补全引号与括号。
     */
    static String repairIncompleteDisputeObject(String frag) {
        if (frag == null || frag.isBlank() || frag.charAt(0) != '{') {
            return null;
        }
        if (!frag.contains("\"title\"") && !frag.contains("\"id\"")) {
            return null;
        }
        String collapsed = collapseRunawayStringFields(frag);
        String closed = forceCloseJsonFragment(collapsed);
        if (closed == null || closed.length() < 8) {
            return null;
        }
        if (!closed.contains("\"title\"") && !closed.contains("\"id\"")) {
            return null;
        }
        return closed;
    }

    /** 折叠 retrievalQuery / factBasis 等字段中的重复刷屏。 */
    static String collapseRunawayStringFields(String frag) {
        String out = collapseJsonStringField(frag, "retrievalQuery", 60);
        out = collapseJsonStringField(out, "factBasis", 200);
        out = collapseJsonStringField(out, "title", 30);
        out = collapseJsonStringField(out, "elaboration", 800);
        return out;
    }

    /**
     * 截断或折叠指定 JSON 字符串字段的值；字段未闭合时截到内容末尾并补引号由 forceClose 处理。
     */
    static String collapseJsonStringField(String frag, String field, int maxLen) {
        String key = "\"" + field + "\":\"";
        int idx = frag.indexOf(key);
        if (idx < 0) {
            return frag;
        }
        int valStart = idx + key.length();
        boolean escape = false;
        int valEnd = -1;
        for (int i = valStart; i < frag.length(); i++) {
            char c = frag.charAt(i);
            if (escape) {
                escape = false;
                continue;
            }
            if (c == '\\') {
                escape = true;
                continue;
            }
            if (c == '"') {
                valEnd = i;
                break;
            }
        }
        String rawVal = valEnd < 0 ? frag.substring(valStart) : frag.substring(valStart, valEnd);
        String cleaned = collapseRepeatedPhrase(rawVal, maxLen);
        if (valEnd < 0) {
            return frag.substring(0, valStart) + escapeJsonString(cleaned) + "\"";
        }
        return frag.substring(0, valStart) + escapeJsonString(cleaned) + frag.substring(valEnd);
    }

    /** 检测短句重复刷屏，只保留一轮并截断到 maxLen。 */
    static String collapseRepeatedPhrase(String value, int maxLen) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String s = value;
        // 从短到长找最小重复单元，避免把「同一句×4」当成单元留下
        for (int n = 6; n <= Math.min(48, s.length() / 3); n++) {
            String unit = s.substring(0, n);
            int count = 1;
            int i = n;
            while (i + n <= s.length() && s.regionMatches(i, unit, 0, n)) {
                count++;
                i += n;
            }
            if (count >= 3 && !isUniformRun(unit)) {
                s = unit;
                break;
            }
        }
        if (s.length() > maxLen) {
            return s.substring(0, maxLen);
        }
        return s;
    }

    /** 单字符刷屏（如 yyyyy）不视为「死循环短句」，留给 truncate 处理。 */
    private static boolean isUniformRun(String unit) {
        if (unit == null || unit.isEmpty()) {
            return true;
        }
        char c0 = unit.charAt(0);
        for (int i = 1; i < unit.length(); i++) {
            if (unit.charAt(i) != c0) {
                return false;
            }
        }
        return true;
    }

    static String escapeJsonString(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** 若字符串未闭合或括号未闭合，补全到可解析的对象片段。 */
    static String forceCloseJsonFragment(String frag) {
        boolean inString = false;
        boolean escape = false;
        int braceDepth = 0;
        for (int i = 0; i < frag.length(); i++) {
            char c = frag.charAt(i);
            if (escape) {
                escape = false;
                continue;
            }
            if (inString && c == '\\') {
                escape = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (c == '{') {
                braceDepth++;
            } else if (c == '}') {
                braceDepth--;
            }
        }
        StringBuilder sb = new StringBuilder(frag);
        if (inString) {
            sb.append('"');
        }
        while (braceDepth > 0) {
            sb.append('}');
            braceDepth--;
        }
        return sb.toString();
    }

    private static int indexOfIgnoreCase(String haystack, String needle) {
        return haystack.toLowerCase().indexOf(needle.toLowerCase());
    }

    /** 去除首尾 ```json / ``` 代码围栏。 */
    private static String stripCodeFence(String raw) {
        String trimmed = raw.trim();
        if (!trimmed.contains("```")) {
            return trimmed;
        }

        // 优先处理带 json 标注的围栏（即使围栏前面有前置说明文字）
        int start = trimmed.indexOf("```json");
        if (start >= 0) {
            int firstNl = trimmed.indexOf('\n', start);
            if (firstNl >= 0) {
                String afterStart = trimmed.substring(firstNl + 1);
                int fence = afterStart.lastIndexOf("```");
                if (fence >= 0) {
                    return afterStart.substring(0, fence).trim();
                }
                return afterStart.trim();
            }
        }

        // 次选：通用三引号围栏，兼容形式 ```\n{...}\n```
        if (trimmed.startsWith("```")) {
            int firstNl = trimmed.indexOf('\n');
            if (firstNl >= 0) {
                trimmed = trimmed.substring(firstNl + 1);
            }
            int fence = trimmed.lastIndexOf("```");
            if (fence >= 0) {
                trimmed = trimmed.substring(0, fence);
            }
        }

        return trimmed;
    }

    /**
     * 延展分析：items 为唯一模型输出；questions 仅从 items.question 派生，禁止 questions-only 提升为空 answer。
     */
    public static String normalizeExtendJson(ObjectMapper mapper, String json) throws Exception {
        JsonNode root = mapper.readTree(json);
        if (!(root instanceof ObjectNode obj)) {
            return json;
        }
        obj.remove("questions");
        JsonNode items = obj.get("items");
        if (items != null && items.isArray()) {
            ArrayNode qarr = obj.putArray("questions");
            for (JsonNode it : items) {
                if (it != null && it.has("question") && it.get("question").isTextual()) {
                    String q = it.get("question").asText("").trim();
                    if (!q.isEmpty()) {
                        qarr.add(q);
                    }
                }
            }
        }
        return mapper.writeValueAsString(obj);
    }

    /**
     * 法律意见：heading/content 与 PRD 的 h/body 互相同步。
     */
    public static String normalizeOpinionJson(ObjectMapper mapper, String json) throws Exception {
        JsonNode root = mapper.readTree(json);
        if (!(root instanceof ObjectNode obj)) {
            return json;
        }
        JsonNode sections = obj.get("sections");
        if (sections == null || !sections.isArray()) {
            return json;
        }
        for (JsonNode sec : sections) {
            if (!(sec instanceof ObjectNode s)) {
                continue;
            }
            copyAlias(s, "heading", "h");
            copyAlias(s, "h", "heading");
            copyAlias(s, "content", "body");
            copyAlias(s, "text", "body");
            copyAlias(s, "body", "content");
        }
        return mapper.writeValueAsString(obj);
    }

    private static void copyAlias(ObjectNode node, String from, String to) {
        JsonNode src = node.get(from);
        JsonNode dst = node.get(to);
        boolean dstBlank = dst == null || dst.isNull() || (dst.isTextual() && dst.asText().isBlank());
        if (dstBlank && src != null && src.isTextual() && !src.asText().isBlank()) {
            node.put(to, src.asText());
        }
    }
}
