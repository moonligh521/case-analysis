package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.material.MaterialAtomicFact;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 从会话 FactPack 按需返回原子证据；不把整包材料下传模型。 */
@Component
public class FactPackEvidenceResolver implements EvidenceResolver {
    private final CaseAnalysisSessionRepository repository;
    private final MaterialFactQuery materialFactQuery;
    public FactPackEvidenceResolver(CaseAnalysisSessionRepository repository, MaterialFactQuery materialFactQuery) {
        this.repository = repository; this.materialFactQuery = materialFactQuery;
    }
    @Override public String toolType() { return "FACT_PACK"; }
    @Override public List<ToolEvidence> resolve(EvidenceRequest req) {
        if (req == null || !StringUtils.hasText(req.getSessionId())) return List.of();
        if (req.getFactIds() != null && !req.getFactIds().isEmpty()) {
            List<ToolEvidence> exact = new ArrayList<>();
            for (MaterialAtomicFact fact : materialFactQuery.findFactsByIds(req.getFactIds(), Math.max(1, req.getLimit()))) {
                exact.add(ToolEvidence.builder().traceId(req.getTraceId()).nodeCode(req.getNodeCode())
                        .toolType(toolType()).toolName("atomic-fact-store").sourceId("fact:" + fact.factId())
                        .locator("pages:" + fact.pageFrom() + "-" + fact.pageTo()).quote(fact.quoteText())
                        .factIds(List.of(fact.factId())).score(fact.confidence() == null ? 0.65 : fact.confidence().doubleValue()).build());
            }
            if (!exact.isEmpty()) return exact;
        }
        var doc = repository.findById(req.getSessionId()).orElse(null);
        if (doc == null || doc.getSync() == null || doc.getSync().getAttachmentFactPacks() == null) return List.of();
        List<ToolEvidence> out = new ArrayList<>();
        String query = req.getQuery() == null ? "" : req.getQuery();
        for (String pack : doc.getSync().getAttachmentFactPacks()) {
            if (!StringUtils.hasText(pack) || (!query.isBlank() && !pack.contains(query))) continue;
            out.add(ToolEvidence.builder().traceId(req.getTraceId()).nodeCode(req.getNodeCode())
                    .toolType(toolType()).toolName("session-fact-pack")
                    .sourceId("fact-pack:" + Integer.toUnsignedString(pack.hashCode(), 16))
                    .locator("session:" + req.getSessionId()).quote(pack.substring(0, Math.min(pack.length(), 800)))
                    .factIds(req.getFactIds() == null ? List.of() : req.getFactIds()).score(1.0).build());
            if (out.size() >= Math.max(1, req.getLimit())) break;
        }
        return out;
    }
}
