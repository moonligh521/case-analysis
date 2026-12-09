package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 页段 map：每一项均带稳定 factId、页码和最小引文，reduce 只消费事实引用而非原文。 */
@Service
public class LargeMaterialFactMapper {
    private final ObjectMapper mapper;
    private final AcceptanceFactExtractor acceptanceFactExtractor;

    public LargeMaterialFactMapper(ObjectMapper mapper) {
        this.mapper = mapper;
        this.acceptanceFactExtractor = new AcceptanceFactExtractor();
    }

    public List<LargeMaterialRuntimeRepository.AtomicFact> map(String fileName, LargeMaterialRuntimeRepository.PageSegment segment) {
        JsonNode root = MaterialHeuristicKeyFacts.build(mapper, fileName, segment.sourceText());
        List<LargeMaterialRuntimeRepository.AtomicFact> out = new ArrayList<>();
        add(out, segment, "PARTY", root.path("parties"));
        JsonNode tx = root.path("transaction");
        add(out, segment, "AMOUNT", tx.path("contractAmounts"));
        add(out, segment, "PAYMENT", tx.path("paymentTerms"));
        add(out, segment, "DELIVERY", tx.path("deliveryTerms"));
        add(out, segment, "WARRANTY", tx.path("warrantyTerms"));
        add(out, segment, "EVENT", root.path("events"));
        addAcceptance(out, segment);
        return out;
    }

    /**
     * 验收是后续付款条件的重要事实类型。仅标记原文中可定位的验收表述，
     * 不将其升级为“验收条件已成就”；整改风险单独产出 RECTIFICATION_RISK 原子事实。
     */
    private void addAcceptance(List<LargeMaterialRuntimeRepository.AtomicFact> out,
            LargeMaterialRuntimeRepository.PageSegment segment) {
        AcceptanceFactExtractor.Extraction extracted = acceptanceFactExtractor.extract(segment.sourceText());
        if (!extracted.acceptanceContext()) {
            return;
        }
        for (String quote : extracted.normalAcceptanceQuotes()) {
            addNormalAcceptanceFact(out, segment, quote, extracted.acceptanceContextKind(),
                    !extracted.rectificationItems().isEmpty());
        }
        if (!extracted.rectificationItems().isEmpty()) {
            addRectificationRiskFact(out, segment, extracted);
        }
    }

    private void addNormalAcceptanceFact(
            List<LargeMaterialRuntimeRepository.AtomicFact> out,
            LargeMaterialRuntimeRepository.PageSegment segment,
            String quote,
            String acceptanceContextKind,
            boolean hasRectificationRisk) {
        if (!StringUtils.hasText(quote)) {
            return;
        }
        String type = "ACCEPTANCE";
        String key = LargeMaterialRuntimeRepository.digestFactKey(type, quote);
        String factId = factId(segment, type, quote);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quote", quote);
        payload.put("certainty", "UNCERTAIN");
        payload.put("acceptanceContext", acceptanceContextKind);
        payload.put("hasRectificationRisk", hasRectificationRisk);
        out.add(new LargeMaterialRuntimeRepository.AtomicFact(
                factId, type, key, payload, segment.pageFrom(), segment.pageTo(), quote,
                new BigDecimal("0.6500"), "TO_VERIFY"));
    }

    private void addRectificationRiskFact(
            List<LargeMaterialRuntimeRepository.AtomicFact> out,
            LargeMaterialRuntimeRepository.PageSegment segment,
            AcceptanceFactExtractor.Extraction extracted) {
        String joined = String.join("；", extracted.rectificationItems());
        String quote = "整改事项：" + joined;
        String type = "ACCEPTANCE";
        String normalized = AcceptanceFactExtractor.normalizeQuote(quote);
        String key = "ACCEPTANCE_RECTIFICATION:" + normalized;
        String factId = factId(segment, type, quote);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("kind", "RECTIFICATION_RISK");
        payload.put("items", extracted.rectificationItems());
        payload.put("acceptanceContext", extracted.acceptanceContextKind());
        payload.put("certainty", "UNCERTAIN");
        out.add(new LargeMaterialRuntimeRepository.AtomicFact(
                factId, type, key, payload, segment.pageFrom(), segment.pageTo(), quote,
                new BigDecimal("0.6500"), "TO_VERIFY"));
    }

    private static String factId(LargeMaterialRuntimeRepository.PageSegment segment, String type, String quote) {
        return sha256(segment.sourceHash() + "|" + type + ":" + normalize(quote)).substring(0, 48);
    }

    private void add(List<LargeMaterialRuntimeRepository.AtomicFact> out, LargeMaterialRuntimeRepository.PageSegment segment,
            String type, JsonNode values) {
        if (values == null || !values.isArray()) return;
        for (JsonNode value : values) {
            String quote = text(value, "quote", "text", "conditions", "value", "name", "description");
            if (!StringUtils.hasText(quote)) continue;
            String key = LargeMaterialRuntimeRepository.digestFactKey(type, quote);
            String factId = factId(segment, type, quote);
            out.add(new LargeMaterialRuntimeRepository.AtomicFact(factId, type, key, mapper.convertValue(value, Object.class),
                    segment.pageFrom(), segment.pageTo(), quote.substring(0, Math.min(quote.length(), 1200)),
                    new BigDecimal("0.6500"), "TO_VERIFY"));
        }
    }

    private static String text(JsonNode node, String... names) {
        for (String name : names) if (node.hasNonNull(name) && StringUtils.hasText(node.get(name).asText())) return node.get(name).asText().trim();
        return "";
    }
    private static String normalize(String value) { return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT); }
    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64); for (byte b : digest) out.append(String.format("%02x", b)); return out.toString();
        } catch (Exception e) { throw new IllegalStateException("原子事实哈希失败", e); }
    }
}
