package com.moonligh.caseanalysis.material;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/** 案件级材料事实集的派生存储；原子事实仍是唯一证据源。 */
@Repository
public class JdbcCaseMaterialFactSetStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcCaseMaterialFactSetStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public CaseMaterialFactSet rebuild(String sessionId, List<MaterialAttachmentRef> refs, String analysisFocus,
            List<SourceFact> sourceFacts) {
        String version = version(refs);
        String id = digest(sessionId + "|" + version).substring(0, 48);
        LinkedHashMap<String, List<SourceFact>> groups = new LinkedHashMap<>();
        for (SourceFact fact : sourceFacts) {
            groups.computeIfAbsent(fact.type() + "|" + canonical(fact), ignored -> new ArrayList<>()).add(fact);
        }
        List<CaseMaterialFactSet.CaseMaterialFact> facts = new ArrayList<>();
        List<CaseMaterialFactSet.CaseMaterialConflict> conflicts = new ArrayList<>();
        LinkedHashSet<String> themes = new LinkedHashSet<>();
        LinkedHashSet<String> warnings = new LinkedHashSet<>();
        for (List<SourceFact> group : groups.values()) {
            SourceFact first = group.get(0);
            themes.add(first.type());
            String caseFactId = digest(id + "|" + first.type() + "|" + canonical(first)).substring(0, 48);
            List<CaseMaterialFactSet.EvidenceRef> evidence = group.stream().map(this::evidence).toList();
            facts.add(new CaseMaterialFactSet.CaseMaterialFact(caseFactId, first.type(), canonical(first),
                    first.payload(), evidence));
            if (isRectification(first)) warnings.add("RECTIFICATION_RISK");
        }
        detectConflicts(sourceFacts, conflicts);
        if (!conflicts.isEmpty()) warnings.add("FACT_CONFLICT");
        List<String> missing = missingThemes(themes, analysisFocus);
        String readiness = missing.isEmpty()
                ? (warnings.isEmpty() ? "CASE_READY" : "CASE_READY_WITH_RISKS")
                : "CASE_BLOCKED";
        CaseMaterialFactSet result = new CaseMaterialFactSet(id, sessionId, version, readiness,
                List.copyOf(themes), missing, List.copyOf(warnings), facts, conflicts);
        persist(result);
        return result;
    }

    public CaseMaterialFactSet findLatest(String sessionId) {
        List<CaseMaterialFactSet> rows = jdbc.query("SELECT case_fact_set_id,session_id,version,status,quality_json FROM legal_case_material_fact_set WHERE session_id=? ORDER BY update_dt DESC LIMIT 1",
                (rs, row) -> readSet(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), sessionId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void persist(CaseMaterialFactSet set) {
        jdbc.update("DELETE FROM legal_case_material_evidence_ref WHERE case_fact_set_id=?", set.caseFactSetId());
        jdbc.update("DELETE FROM legal_case_material_fact WHERE case_fact_set_id=?", set.caseFactSetId());
        jdbc.update("INSERT INTO legal_case_material_fact_set(case_fact_set_id,session_id,version,status,quality_json) VALUES(?,?,?,?,CAST(? AS JSON)) ON DUPLICATE KEY UPDATE status=VALUES(status),quality_json=VALUES(quality_json)",
                set.caseFactSetId(), set.sessionId(), set.version(), set.readiness(), json(summary(set)));
        for (CaseMaterialFactSet.CaseMaterialFact fact : set.facts()) {
            jdbc.update("INSERT INTO legal_case_material_fact(case_fact_id,case_fact_set_id,fact_type,normalized_key,payload_json) VALUES(?,?,?,?,CAST(? AS JSON))",
                    fact.caseFactId(), set.caseFactSetId(), fact.type(), fact.normalizedKey(), json(fact.payload()));
            for (CaseMaterialFactSet.EvidenceRef ref : fact.evidenceRefs()) {
                jdbc.update("INSERT INTO legal_case_material_evidence_ref(case_fact_id,case_fact_set_id,attachment_id,file_name,page_from,page_to,fact_id,quote_text,confidence) VALUES(?,?,?,?,?,?,?,?,?)",
                        fact.caseFactId(), set.caseFactSetId(), ref.attachmentId(), ref.fileName(), ref.pageFrom(), ref.pageTo(), ref.factId(), ref.quote(), ref.confidence());
            }
        }
    }

    private CaseMaterialFactSet readSet(String id, String sessionId, String version, String status, String qualityJson) {
        Map<String, Object> quality = map(qualityJson);
        List<CaseMaterialFactSet.CaseMaterialFact> facts = jdbc.query("SELECT case_fact_id,fact_type,normalized_key,payload_json FROM legal_case_material_fact WHERE case_fact_set_id=? ORDER BY fact_type,case_fact_id",
                (rs, row) -> new CaseMaterialFactSet.CaseMaterialFact(rs.getString(1), rs.getString(2), rs.getString(3), map(rs.getString(4)), evidence(id, rs.getString(1))), id);
        List<CaseMaterialFactSet.CaseMaterialConflict> conflicts = conflicts(quality.get("conflicts"));
        return new CaseMaterialFactSet(id, sessionId, version, status, strings(quality.get("coveredThemes")), strings(quality.get("missingThemes")), strings(quality.get("warnings")), facts, conflicts);
    }

    private List<CaseMaterialFactSet.EvidenceRef> evidence(String setId, String factId) {
        return jdbc.query("SELECT attachment_id,file_name,page_from,page_to,fact_id,quote_text,confidence FROM legal_case_material_evidence_ref WHERE case_fact_set_id=? AND case_fact_id=? ORDER BY attachment_id,page_from",
                (rs, row) -> new CaseMaterialFactSet.EvidenceRef(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString(6), rs.getString(7)), setId, factId);
    }

    private CaseMaterialFactSet.EvidenceRef evidence(SourceFact fact) {
        return new CaseMaterialFactSet.EvidenceRef(fact.attachmentId(), fact.fileName(), fact.pageFrom(), fact.pageTo(), fact.factId(), fact.quote(), fact.confidence() == null ? null : fact.confidence().toPlainString());
    }

    private static List<String> missingThemes(Collection<String> themes, String focus) {
        List<String> missing = new ArrayList<>();
        for (String required : List.of("PARTY", "AMOUNT", "PAYMENT")) if (!themes.contains(required)) missing.add(required);
        if (!themes.contains("DELIVERY") && !themes.contains("ACCEPTANCE")) missing.add("DELIVERY_OR_ACCEPTANCE");
        if (StringUtils.hasText(focus) && (focus.contains("催收") || focus.contains("欠款")) && !themes.contains("EVENT")) missing.add("COLLECTION_EVENT");
        return missing;
    }

    private static void detectConflicts(List<SourceFact> facts, List<CaseMaterialFactSet.CaseMaterialConflict> out) {
        Map<String, LinkedHashSet<String>> amounts = new LinkedHashMap<>();
        for (SourceFact fact : facts) {
            if (!"AMOUNT".equals(fact.type())) continue;
            String scope = text(fact.payload(), "kind", "label", "name");
            amounts.computeIfAbsent(scope.isBlank() ? "AMOUNT" : scope, ignored -> new LinkedHashSet<>()).add(canonical(fact));
        }
        for (Map.Entry<String, LinkedHashSet<String>> e : amounts.entrySet()) {
            if (e.getValue().size() > 1) out.add(new CaseMaterialFactSet.CaseMaterialConflict("AMOUNT", e.getKey(), List.of(), "同一金额语义存在不同数值或表述，须人工核验"));
        }
    }

    private static String canonical(SourceFact fact) {
        String value = switch (fact.type()) {
            case "PARTY" -> text(fact.payload(), "name", "role", "quote");
            case "AMOUNT" -> text(fact.payload(), "amount", "value", "quote");
            case "PAYMENT", "DELIVERY", "ACCEPTANCE", "WARRANTY", "EVENT" -> text(fact.payload(), "conditions", "description", "quote", "text");
            default -> fact.quote();
        };
        return value.replaceAll("[\\s，,。；;：:]", "").toLowerCase(Locale.ROOT);
    }

    private static boolean isRectification(SourceFact fact) {
        return "ACCEPTANCE".equals(fact.type()) && "RECTIFICATION_RISK".equals(String.valueOf(fact.payload().get("kind")));
    }

    private static String text(Map<String, Object> map, String... keys) {
        for (String key : keys) if (map != null && map.get(key) != null && StringUtils.hasText(String.valueOf(map.get(key)))) return String.valueOf(map.get(key));
        return "";
    }
    private Map<String, Object> map(String json) {
        try {
            if (json == null) return Map.of();
            var node = mapper.readTree(json);
            if (node != null && node.isTextual()) node = mapper.readTree(node.asText());
            return node == null || !node.isObject()
                    ? Map.of()
                    : mapper.convertValue(node, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
    private List<String> strings(Object value) { return value instanceof List<?> list ? list.stream().filter(Objects::nonNull).map(String::valueOf).toList() : List.of(); }
    private List<CaseMaterialFactSet.CaseMaterialConflict> conflicts(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(Map.class::isInstance).map(Map.class::cast)
                .map(item -> new CaseMaterialFactSet.CaseMaterialConflict(
                        String.valueOf(item.getOrDefault("type", "")),
                        String.valueOf(item.getOrDefault("normalizedKey", "")),
                        strings(item.get("factIds")),
                        String.valueOf(item.getOrDefault("reason", ""))))
                .toList();
    }
    private String json(Object value) { try { return mapper.writeValueAsString(value); } catch (Exception e) { throw new IllegalStateException("案件材料事实序列化失败", e); } }
    private static Map<String, Object> summary(CaseMaterialFactSet set) { Map<String, Object> out = new LinkedHashMap<>(); out.put("coveredThemes", set.coveredThemes()); out.put("missingThemes", set.missingThemes()); out.put("warnings", set.warnings()); out.put("conflicts", set.conflicts()); return out; }
    private static String version(List<MaterialAttachmentRef> refs) { return digest(refs == null ? "" : refs.stream().filter(Objects::nonNull).sorted(Comparator.comparing(MaterialAttachmentRef::attachmentId)).map(r -> r.attachmentId()+"@"+r.materialVersion()).reduce("", (a,b)->a+"|"+b)); }
    private static String digest(String raw) { try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); } }

    public record SourceFact(String attachmentId, String materialVersion, String fileName, String factId, String type,
            Map<String, Object> payload, int pageFrom, int pageTo, String quote, BigDecimal confidence) {}
}
