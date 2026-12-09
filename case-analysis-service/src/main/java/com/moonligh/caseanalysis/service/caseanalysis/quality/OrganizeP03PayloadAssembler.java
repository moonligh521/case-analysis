package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 组装 P03 入参：用户录入框优先于 OCR 附件摘要。
 */
public final class OrganizeP03PayloadAssembler {

    /** P03 的业务上下文上限；其余空间由 system/schema/模型输出使用。 */
    static final int P03_CONTEXT_CHARS = 4_400;

    /**
     * 通用数组合包上限。必须给 priorityRules + userInput + JSON 信封留空；
     * 3200 会把信封顶到 4400 以外（现场 4492）。
     */
    static final int GENERAL_PACK_CHARS = 2_400;

    /** Exposed for node-run observability; callers must not use it to silently truncate facts. */
    public static int contextBudgetChars() {
        return P03_CONTEXT_CHARS;
    }

    public record P03FragmentMeta(
            String payload,
            int sourcePackIndex,
            List<String> jsonPaths,
            Map<String, Integer> atomicCounts,
            boolean isCoreClausePack,
            int inputChars) {}

    private record PackFragment(
            String json,
            int sourcePackIndex,
            List<String> jsonPaths,
            Map<String, Integer> atomicCounts,
            boolean isCoreClausePack) {}

    /** Whether a generated shard carries the payment core facts used as the P03 quality anchor. */
    public static boolean hasPaymentCorePack(List<P03FragmentMeta> metas) {
        if (metas == null) return false;
        return metas.stream().anyMatch(P03FragmentMeta::isCoreClausePack);
    }

    static final String PRIORITY_RULES =
            "【信源权重】userInput（用户录入框：案情概要、分析重点、法院、法官）为律师确认的一手信息，"
                    + "在当事人、案由、关键事实、诉请等核心字段上优先于 attachmentOcrDigest（OCR/识别摘录）。"
                    + "userInput 已写明的关键信息须直接采用；OCR 仅补充 userInput 未覆盖的细节，不得改写或覆盖。"
                    + "二者冲突时以 userInput 为准；冲突点不要写入 pendingChecks。"
                    + "facts 仅写可核对的确定事实：来自用户录入标 [用户陈述]；来自附件标 [材料:文件名]（可附页码如 [材料:合同.pdf · p.3]）。"
                    + "pendingChecks 仅写模型总结/推断候选项（无材料锚点的归纳），禁止写入 OCR 冲突、缺附件、要素缺口等系统告警。"
                    + "【合同特别规则】附件出现付款计划、付款条件、验收条件、质保金或违约金时，必须逐项写入 facts，"
                    + "保留期次、比例/金额、条件、期限及来源页；不得把已出现的合同条款写成“未列明”或“是否存在待核”。"
                    + "用户摘要中“分期付款”等概括不能覆盖合同原文已明确的付款条款；合同原文优先决定期次、比例、金额、触发条件和期限，"
                    + "用户输入优先决定当事人立场、实际履行和主张金额。"
                    + "用户主张的欠款金额、单方催款表金额应标记为[用户陈述]或[材料]线索，不得写成双方已确认的结算事实。"
                    + "质保金期限与产品保修期限分别记录，禁止合并。"
                    + "禁止把纯 AI 归纳标进 facts。"
                    + "输出 JSON 时字符串内禁止未转义英文双引号，条款编号直接写 3.1条 即可。";

    private OrganizeP03PayloadAssembler() {}

    public static String build(ObjectMapper mapper, CaseSyncSnapshot sync) throws JsonProcessingException {
        List<String> payloads = buildChunks(mapper, sync);
        // Backward-compatible single-payload entry point. P03 itself uses buildChunks.
        return payloads.get(0);
    }

    /**
     * Produces independently valid P03 inputs.  A large case is processed in attachment-sized
     * batches instead of dropping atomic facts merely to fit a single model context.
     */
    public static List<String> buildChunks(ObjectMapper mapper, CaseSyncSnapshot sync) throws JsonProcessingException {
        return buildChunksWithMeta(mapper, sync).stream().map(P03FragmentMeta::payload).toList();
    }

    public static List<P03FragmentMeta> buildChunksWithMeta(ObjectMapper mapper, CaseSyncSnapshot sync)
            throws JsonProcessingException {
        List<String> packs = sync == null || sync.getAttachmentFactPacks() == null
                ? List.of() : sync.getAttachmentFactPacks();
        List<String> digests = sync == null || sync.getAttachmentDigest() == null
                ? List.of() : sync.getAttachmentDigest();
        if (packs.isEmpty()) {
            return List.of(toMeta(buildPayload(mapper, sync, List.of(), digests), 0, List.of(), Map.of(), false));
        }

        // A material card can itself contain many atomic facts (notably a long contract's
        // payment terms). Expand it into element-sized fragments before attachment batching.
        List<PackFragment> expandedPacks = new ArrayList<>();
        List<String> expandedDigests = new ArrayList<>();
        for (int i = 0; i < packs.size(); i++) {
            String pack = packs.get(i);
            String digest = i < digests.size() ? digests.get(i) : "";
            for (PackFragment fragment : splitPackByElement(mapper, pack, i)) {
                expandedPacks.add(fragment);
                // The digest is only auxiliary; repeating it for every atomic fragment wastes budget.
                expandedDigests.add(expandedPacks.size() == 1 || !fragment.json().equals(pack) ? "" : digest);
            }
        }

        List<P03FragmentMeta> result = new ArrayList<>();
        List<PackFragment> batch = new ArrayList<>();
        List<String> batchDigests = new ArrayList<>();
        for (int i = 0; i < expandedPacks.size(); i++) {
            PackFragment pack = expandedPacks.get(i);
            if (pack == null || pack.json() == null || pack.json().isBlank()) continue;
            String digest = expandedDigests.get(i);
            List<PackFragment> candidate = new ArrayList<>(batch);
            candidate.add(pack);
            List<String> candidateDigests = new ArrayList<>(batchDigests);
            candidateDigests.add(digest);
            try {
                buildPayload(mapper, sync, jsons(candidate), candidateDigests);
                batch = candidate;
                batchDigests = candidateDigests;
            } catch (IllegalStateException tooLarge) {
                if (batch.isEmpty()) throw tooLarge;
                result.add(assembleMeta(mapper, sync, batch, batchDigests));
                batch = new ArrayList<>(List.of(pack));
                batchDigests = new ArrayList<>(List.of(digest));
                buildPayload(mapper, sync, jsons(batch), batchDigests);
            }
        }
        if (!batch.isEmpty()) result.add(assembleMeta(mapper, sync, batch, batchDigests));
        return result;
    }

    /** Splits a material card only at JSON element boundaries; no payment term is discarded. */
    private static List<PackFragment> splitPackByElement(ObjectMapper mapper, String pack, int sourcePackIndex) {
        if (pack == null || pack.isBlank()) return List.of();
        try {
            JsonNode parsed = mapper.readTree(pack);
            if (!parsed.isObject()) return List.of(unsplitFragment(pack, sourcePackIndex));
            ObjectNode base = JsonNodeFactory.instance.objectNode();
            List<PackFragment> fragments = new ArrayList<>();
            parsed.fields().forEachRemaining(field -> {
                String key = field.getKey();
                JsonNode value = field.getValue();
                if (!value.isContainerNode()) base.set(key, value);
            });
            parsed.fields().forEachRemaining(field -> {
                JsonNode value = field.getValue();
                if (value.isArray()) {
                    ObjectNode asObject = JsonNodeFactory.instance.objectNode();
                    asObject.set(field.getKey(), value);
                    List<JsonNode> packed = isCoreFactField(field.getKey())
                            ? splitCoreArrays(asObject, 4)
                            : packGeneralArrays(mapper, asObject, GENERAL_PACK_CHARS);
                    if (packed.isEmpty()) {
                        fragments.add(fragmentJson(mapper, base, field.getKey(), value, sourcePackIndex));
                    } else {
                        for (JsonNode fragment : packed) {
                            JsonNode packedValue = fragment.isObject() && fragment.has(field.getKey())
                                    ? fragment.get(field.getKey()) : fragment;
                            fragments.add(fragmentJson(mapper, base, field.getKey(), packedValue, sourcePackIndex));
                        }
                    }
                } else if (value.isObject()) {
                    // Core contract arrays travel together (group of 4). General evidence
                    // (events, facts, evidencePurposes) shares attachment-sized packs so
                    // round-28 does not emit one near-full shard per event.
                    List<JsonNode> coreFragments = splitCoreArrays(value, 4);
                    for (JsonNode coreFragment : coreFragments) {
                        fragments.add(fragmentJson(mapper, base, field.getKey(), coreFragment, sourcePackIndex));
                    }
                    List<JsonNode> generalFragments = packGeneralArrays(mapper, value, GENERAL_PACK_CHARS);
                    if (coreFragments.isEmpty() && generalFragments.isEmpty()) {
                        fragments.add(fragmentJson(mapper, base, field.getKey(), value, sourcePackIndex));
                    } else {
                        for (JsonNode fragment : generalFragments) {
                            fragments.add(fragmentJson(mapper, base, field.getKey(), fragment, sourcePackIndex));
                        }
                    }
                }
            });
            return fragments.isEmpty() ? List.of(unsplitFragment(pack, sourcePackIndex)) : fragments;
        } catch (Exception ignored) {
            return List.of(unsplitFragment(pack, sourcePackIndex));
        }
    }

    /**
     * Groups every core array in the same object into one fragment per group of {@code groupSize}.
     * Payment, price, parties, acceptance, warranty and breach stay together; scalars are copied
     * once per group instead of once per core field.
     */
    private static List<JsonNode> splitCoreArrays(JsonNode value, int groupSize) {
        if (value == null || !value.isObject() || groupSize <= 0) return List.of();
        ObjectNode scalarBase = JsonNodeFactory.instance.objectNode();
        List<Map.Entry<String, JsonNode>> coreArrays = new ArrayList<>();
        value.fields().forEachRemaining(field -> {
            JsonNode child = field.getValue();
            if (!child.isArray()) {
                scalarBase.set(field.getKey(), child);
            } else if (isCoreFactField(field.getKey()) && child.size() > 0) {
                coreArrays.add(Map.entry(field.getKey(), child));
            }
        });
        if (coreArrays.isEmpty()) return List.of();
        int maxGroups = 0;
        for (Map.Entry<String, JsonNode> entry : coreArrays) {
            maxGroups = Math.max(maxGroups, (entry.getValue().size() + groupSize - 1) / groupSize);
        }
        List<JsonNode> fragments = new ArrayList<>();
        for (int group = 0; group < maxGroups; group++) {
            ObjectNode fragment = scalarBase.deepCopy();
            int start = group * groupSize;
            for (Map.Entry<String, JsonNode> entry : coreArrays) {
                JsonNode child = entry.getValue();
                if (start >= child.size()) continue;
                ArrayNode slice = JsonNodeFactory.instance.arrayNode();
                for (int i = start; i < Math.min(start + groupSize, child.size()); i++) {
                    slice.add(child.get(i));
                }
                fragment.set(entry.getKey(), slice);
            }
            fragments.add(fragment);
        }
        return fragments;
    }

    /**
     * Packs non-core arrays (events, facts, evidencePurposes, …) into General objects until the
     * serialized FactPack body exceeds {@code charBudget}. A single oversized element is still kept.
     */
    private static List<JsonNode> packGeneralArrays(ObjectMapper mapper, JsonNode value, int charBudget) {
        if (value == null || !value.isObject()) return List.of();
        ObjectNode scalarBase = JsonNodeFactory.instance.objectNode();
        List<Map.Entry<String, JsonNode>> generalArrays = new ArrayList<>();
        value.fields().forEachRemaining(field -> {
            JsonNode child = field.getValue();
            if (!child.isArray()) {
                scalarBase.set(field.getKey(), child);
            } else if (!isCoreFactField(field.getKey()) && child.size() > 0) {
                generalArrays.add(Map.entry(field.getKey(), child));
            }
        });
        if (generalArrays.isEmpty()) return List.of();
        List<JsonNode> fragments = new ArrayList<>();
        ObjectNode current = scalarBase.deepCopy();
        for (Map.Entry<String, JsonNode> entry : generalArrays) {
            for (JsonNode element : entry.getValue()) {
                ObjectNode candidate = current.deepCopy();
                ArrayNode arr = candidate.has(entry.getKey()) && candidate.get(entry.getKey()).isArray()
                        ? (ArrayNode) candidate.get(entry.getKey())
                        : JsonNodeFactory.instance.arrayNode();
                if (!candidate.has(entry.getKey()) || !candidate.get(entry.getKey()).isArray()) {
                    candidate.set(entry.getKey(), arr);
                }
                arr.add(element);
                if (serializedLength(mapper, candidate) > charBudget && hasPackedArrays(current)) {
                    fragments.add(current);
                    current = scalarBase.deepCopy();
                    ArrayNode fresh = JsonNodeFactory.instance.arrayNode();
                    fresh.add(element);
                    current.set(entry.getKey(), fresh);
                } else {
                    current = candidate;
                }
            }
        }
        if (hasPackedArrays(current)) fragments.add(current);
        return fragments;
    }

    private static boolean hasPackedArrays(ObjectNode node) {
        var fields = node.fields();
        while (fields.hasNext()) {
            if (fields.next().getValue().isArray()) return true;
        }
        return false;
    }

    private static int serializedLength(ObjectMapper mapper, JsonNode node) {
        try {
            return mapper.writeValueAsString(node).length();
        } catch (JsonProcessingException e) {
            return node == null ? 0 : node.toString().length();
        }
    }

    private static PackFragment fragmentJson(ObjectMapper mapper, ObjectNode base, String key, JsonNode value,
            int sourcePackIndex) {
        try {
            ObjectNode fragment = base.deepCopy();
            fragment.set(key, value);
            Map<String, Integer> atomicCounts = new LinkedHashMap<>();
            collectAtomicPaths(fragment, "", atomicCounts);
            List<String> jsonPaths = new ArrayList<>(atomicCounts.keySet());
            addLeafAtomicCounts(atomicCounts);
            boolean core = jsonPaths.stream().anyMatch(OrganizeP03PayloadAssembler::pathHasCoreField);
            return new PackFragment(mapper.writeValueAsString(fragment), sourcePackIndex, jsonPaths, atomicCounts, core);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("P03 原子事实分片序列化失败", e);
        }
    }

    /** Leaf keys (paymentTerms) sit beside nested telemetry paths so callers can sum either. */
    private static void addLeafAtomicCounts(Map<String, Integer> atomicCounts) {
        Map<String, Integer> leaves = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : atomicCounts.entrySet()) {
            String path = entry.getKey();
            int dot = path.lastIndexOf('.');
            if (dot >= 0) leaves.merge(path.substring(dot + 1), entry.getValue(), Integer::sum);
        }
        leaves.forEach((key, count) -> atomicCounts.merge(key, count, Integer::sum));
    }

    private static void collectAtomicPaths(JsonNode node, String prefix, Map<String, Integer> counts) {
        if (node == null || node.isNull()) return;
        if (node.isArray()) {
            if (!prefix.isEmpty()) counts.put(prefix, node.size());
            return;
        }
        if (!node.isObject()) return;
        node.fields().forEachRemaining(field -> {
            String path = prefix.isEmpty() ? field.getKey() : prefix + "." + field.getKey();
            JsonNode child = field.getValue();
            if (child.isArray()) counts.put(path, child.size());
            else if (child.isObject()) collectAtomicPaths(child, path, counts);
        });
    }

    private static boolean pathHasCoreField(String path) {
        if (path == null || path.isBlank()) return false;
        for (String part : path.split("\\.")) {
            if (isCoreFactField(part)) return true;
        }
        return false;
    }

    private static PackFragment unsplitFragment(String pack, int sourcePackIndex) {
        return new PackFragment(pack, sourcePackIndex, List.of(), Map.of(), false);
    }

    private static List<String> jsons(List<PackFragment> fragments) {
        List<String> out = new ArrayList<>(fragments.size());
        for (PackFragment fragment : fragments) out.add(fragment.json());
        return out;
    }

    private static P03FragmentMeta assembleMeta(ObjectMapper mapper, CaseSyncSnapshot sync,
            List<PackFragment> batch, List<String> batchDigests) throws JsonProcessingException {
        String payload = buildPayload(mapper, sync, jsons(batch), batchDigests);
        return mergeMeta(payload, batch);
    }

    private static P03FragmentMeta mergeMeta(String payload, List<PackFragment> batch) {
        Set<String> paths = new LinkedHashSet<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        boolean core = false;
        int source = batch.isEmpty() ? 0 : batch.get(0).sourcePackIndex();
        for (PackFragment fragment : batch) {
            paths.addAll(fragment.jsonPaths());
            fragment.atomicCounts().forEach((path, count) -> counts.merge(path, count, Integer::sum));
            core = core || fragment.isCoreClausePack();
        }
        return toMeta(payload, source, new ArrayList<>(paths), counts, core);
    }

    private static P03FragmentMeta toMeta(String payload, int sourcePackIndex, List<String> jsonPaths,
            Map<String, Integer> atomicCounts, boolean isCoreClausePack) {
        String text = payload == null ? "" : payload;
        return new P03FragmentMeta(text, sourcePackIndex, List.copyOf(jsonPaths), Map.copyOf(atomicCounts),
                isCoreClausePack, text.length());
    }

    private static String buildPayload(ObjectMapper mapper, CaseSyncSnapshot sync, List<String> packs,
            List<String> digests) throws JsonProcessingException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("sourcePriority", List.of("userInput", "attachmentOcrDigest"));
        root.put("priorityRules", PRIORITY_RULES);
        root.put("userInput", userInputMap(sync));
        root.put("attachmentOcrDigest", compactDigests(digests, 360));
        root.put("attachmentFactPacks", compactFactPacks(mapper, packs, 260));
        root.put(
                "attachmentOcrNote",
                "以下为 OCR/识别摘录，可信度低于 userInput；不得与用户录入矛盾时强行采信。");
        root.put("factPackRule", "attachmentFactPacks 是不可截断的结构化材料事实。其 CONFIRMED 付款期次必须全部写入 paymentPhases；"
                + "不得因为 attachmentOcrDigest 的概括文字而省略后续期次。");
        // 先压缩低价值摘要/长引文；付款期次本身始终完整保留，绝不按字符串硬截断 JSON。
        if (mapper.writeValueAsString(root).length() > P03_CONTEXT_CHARS) {
            root.put("attachmentOcrDigest", compactDigests(digests, 120));
            root.put("attachmentFactPacks", compactFactPacks(mapper, packs, 120));
            root.put("contextCompression", List.of("COMPACT_OCR_DIGEST", "COMPACT_FACTPACK_QUOTES"));
        }
        String json = mapper.writeValueAsString(root);
        if (json.length() > P03_CONTEXT_CHARS) {
            // 附件摘要不承载不可替代事实，最后只保留文件标识；原子事实仍在 FactPack 内。
            root.put("attachmentOcrDigest", compactDigests(digests, 60));
            root.put("contextCompression", List.of(
                    "COMPACT_OCR_DIGEST", "COMPACT_FACTPACK_QUOTES", "KEEP_ATOMIC_FACTS"));
            json = mapper.writeValueAsString(root);
        }
        if (json.length() > P03_CONTEXT_CHARS) {
            root.put("attachmentFactPacks", compactFactPacks(mapper, packs, 40));
            root.put("attachmentOcrDigest", compactDigests(digests, 40));
            root.put("contextCompression", List.of(
                    "COMPACT_OCR_DIGEST", "COMPACT_FACTPACK_QUOTES", "KEEP_ATOMIC_FACTS", "TIGHT_ENVELOPE"));
            json = mapper.writeValueAsString(root);
        }
        if (json.length() > P03_CONTEXT_CHARS) {
            throw new IllegalStateException("P03 原子事实切片仍超预算 chars=" + json.length()
                    + " budget=" + P03_CONTEXT_CHARS
                    + "；请按附件/要素拆分，不允许丢弃付款计划等关键事实。");
        }
        return "已确认同步案情（用户录入优先于 OCR）：\n" + json;
    }

    private static Map<String, Object> userInputMap(CaseSyncSnapshot sync) {
        Map<String, Object> user = new LinkedHashMap<>();
        if (sync == null) {
            user.put("summary", "");
            user.put("analysisFocus", "");
            user.put("court", "");
            user.put("judge", "");
            return user;
        }
        user.put("summary", nullToEmpty(sync.getSummary()));
        user.put("analysisFocus", nullToEmpty(sync.getAnalysisFocus()));
        user.put("court", nullToEmpty(sync.getCourt()));
        user.put("judge", nullToEmpty(sync.getJudge()));
        return user;
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }

    private static List<String> compactDigests(List<String> digests, int textLimit) {
        if (digests == null || digests.isEmpty()) return List.of();
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String digest : digests) {
            if (digest == null || digest.isBlank()) continue;
            out.add(clip(digest, textLimit));
        }
        return out;
    }

    /**
     * FactPack 的字段结构由材料识别版本演进，故按 JSON 树有界复制。
     * paymentTerms/paymentPhases 永不按条数裁掉，只压缩其中的 quote/text 等长引文。
     */
    private static List<JsonNode> compactFactPacks(ObjectMapper mapper, List<String> packs, int textLimit) {
        if (packs == null || packs.isEmpty()) return List.of();
        java.util.ArrayList<JsonNode> out = new java.util.ArrayList<>();
        for (String pack : packs) {
            if (pack == null || pack.isBlank()) continue;
            try {
                out.add(compactNode(mapper.readTree(pack), "root", textLimit, 0));
            } catch (Exception ignored) {
                // 历史材料卡非 JSON 时仅保留短摘要，不让一个坏卡拖垮整个 P03。
                out.add(mapper.getNodeFactory().textNode(clip(pack, Math.min(textLimit, 120))));
            }
        }
        return out;
    }

    private static JsonNode compactNode(JsonNode node, String key, int textLimit, int depth) {
        if (node == null || node.isNull()) return node;
        if (node.isTextual()) {
            int limit = isLongExcerptField(key) ? Math.min(textLimit, 120) : textLimit;
            return node.textValue().length() <= limit ? node : JsonNodeFactory.instance.textNode(clip(node.textValue(), limit));
        }
        if (node.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            // 数组数量不能作为压缩策略。上游已在 JSON 元素边界分片；若这里再限制
            // paymentTerms/deliveryTerms 等，将在大文件下静默丢失尾部原子事实。
            int max = isAtomicFactArray(key) ? Integer.MAX_VALUE : 8;
            for (int i = 0; i < node.size() && i < max; i++) {
                out.add(compactNode(node.get(i), key, textLimit, depth + 1));
            }
            return out;
        }
        if (node.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            java.util.Iterator<java.util.Map.Entry<String, JsonNode>> fields = node.fields();
            int count = 0;
            while (fields.hasNext() && count++ < 24) {
                var field = fields.next();
                out.set(field.getKey(), compactNode(field.getValue(), field.getKey(), textLimit, depth + 1));
            }
            return out;
        }
        return node;
    }

    private static boolean isAtomicFactArray(String key) {
        return "paymentTerms".equals(key) || "paymentPhases".equals(key)
                || "contractAmounts".equals(key) || "deliveryTerms".equals(key)
                || "warrantyTerms".equals(key) || "subjectMatter".equals(key)
                || "events".equals(key) || "disputeFacts".equals(key)
                || "evidencePurposes".equals(key) || "parties".equals(key)
                || "facts".equals(key);
    }

    /** Core contract fields: grouped together (max 4 payment terms per core fragment). */
    private static boolean isCoreFactField(String key) {
        return "paymentTerms".equals(key) || "paymentPhases".equals(key)
                || "contractAmounts".equals(key) || "parties".equals(key)
                || "deliveryTerms".equals(key) || "warrantyTerms".equals(key)
                || "breachTerms".equals(key) || "acceptanceTerms".equals(key);
    }

    private static boolean isLongExcerptField(String key) {
        return "quote".equals(key) || "text".equals(key) || "content".equals(key)
                || "excerpt".equals(key) || "rawText".equals(key);
    }

    private static String clip(String value, int max) {
        if (value == null) return "";
        String normalized = value.trim();
        return normalized.length() <= max ? normalized : normalized.substring(0, max) + "…";
    }
}
