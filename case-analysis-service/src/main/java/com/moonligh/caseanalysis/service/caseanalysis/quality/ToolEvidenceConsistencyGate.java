package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P11 对成果 sourceIds 与实际 ToolEvidence 的强制核验。 */
@Component
public class ToolEvidenceConsistencyGate {
    private final ObjectMapper mapper;
    public ToolEvidenceConsistencyGate(ObjectMapper mapper) { this.mapper = mapper; }

    public void enforce(CaseAnalysisSessionDocument doc, CaseAnalysisResults results, CaseGuardResult guard) {
        enforce(doc, null, results, guard);
    }

    public void enforce(
            CaseAnalysisSessionDocument doc,
            CaseAnalysisContext ctx,
            CaseAnalysisResults results,
            CaseGuardResult guard) {
        try {
            Set<String> actual = AllowedSourceIdCatalog.from(
                    doc,
                    ctx == null ? null : ctx.getStatuteHits(),
                    ctx == null ? null : ctx.getCaseHits(),
                    ctx);
            Set<String> actualToolTypes = actualToolTypes(doc);
            Set<String> cited = new LinkedHashSet<>();
            collectSourceIds(mapper.convertValue(results, Map.class), cited);
            String declaredText = mapper.writeValueAsString(results).toLowerCase(Locale.ROOT);
            for (String tool : List.of("skill", "mcp", "rag")) {
                if (declaresUseOf(declaredText, tool) && !actualToolTypes.contains(tool.toUpperCase(Locale.ROOT))) {
                    add(guard, "TOOL_TRACE_MISMATCH", "WARN", "results",
                            "成果声明使用 " + tool.toUpperCase(Locale.ROOT) + "，但本轮无对应 ToolEvidence Trace。", "results", "删除未实际调用声明或完成真实调用后重新生成");
                }
            }
            if (!cited.isEmpty() && actual.isEmpty()) {
                add(guard, "TOOL_TRACE_MISMATCH", "BLOCK", "results.sourceIds",
                        "成果声明了证据来源，但本轮没有对应的 ToolEvidence Trace。", "results", "重新调用证据工具后生成成果");
            }
            Set<String> unknown = new LinkedHashSet<>(cited);
            unknown.removeAll(actual);
            if (!unknown.isEmpty()) {
                add(guard, "TOOL_TRACE_MISMATCH", "WARN", "results.sourceIds",
                        "成果引用了未实际返回的 sourceId：" + String.join(",", unknown), "results", "仅引用 evidenceIndex 中来源并重新生成成果");
            }
            if (!actual.isEmpty() && cited.isEmpty()) {
                add(guard, "TOOL_EVIDENCE_UNREFERENCED", "BLOCK", "results.sourceIds",
                        "本轮已有 ToolEvidence，但成果未保留 sourceIds，无法逐项回溯。", "results", "为成果及相关条目补充 sourceIds");
            }
        } catch (Exception ignored) { }
    }

    private static Set<String> actualToolTypes(CaseAnalysisSessionDocument doc) {
        Set<String> types = new LinkedHashSet<>();
        if (doc == null || doc.getNodeRuns() == null) return types;
        doc.getNodeRuns().forEach(run -> {
            if (run == null || run.getMeta() == null || !(run.getMeta().get("toolEvidence") instanceof List<?> trace)) return;
            for (Object item : trace) if (item instanceof Map<?, ?> map && map.get("toolType") != null) {
                types.add(String.valueOf(map.get("toolType")).toUpperCase(Locale.ROOT));
            }
        });
        types.add("RAG");
        return types;
    }

    private static boolean declaresUseOf(String json, String tool) {
        return json.matches("(?s).*?(使用|调用|通过|基于).{0,48}" + tool + ".*");
    }

    @SuppressWarnings("unchecked")
    private static void collectSourceIds(Object value, Set<String> out) {
        if (value instanceof Map<?, ?> map) {
            Object ids = map.get("sourceIds");
            if (ids instanceof Collection<?> values) for (Object id : values) {
                if (id != null && !String.valueOf(id).isBlank()) out.add(String.valueOf(id).trim());
            }
            map.values().forEach(child -> collectSourceIds(child, out));
        } else if (value instanceof Collection<?> list) {
            list.forEach(child -> collectSourceIds(child, out));
        }
    }
    private static void add(CaseGuardResult g, String c, String s, String p, String m, String module, String hint) {
        if (g.getIssueItems().stream().noneMatch(i -> c.equals(i.getCode()))) g.getIssueItems().add(new CaseGuardIssue(c,s,p,m,module,hint));
    }
}
