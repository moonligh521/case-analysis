package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.SessionRetrievalReuse;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 将现有法条 RAG 与案例 MCP 检索结果规范化为可审计 ToolEvidence。 */
@Component
public class LegalRetrievalEvidenceResolver implements EvidenceResolver {
    private final CaseAnalysisSessionRepository repository;
    private final DualPathLegalRagService rag;
    private final PkuLawProperties properties;

    public LegalRetrievalEvidenceResolver(
            CaseAnalysisSessionRepository repository,
            DualPathLegalRagService rag,
            PkuLawProperties properties) {
        this.repository = repository;
        this.rag = rag;
        this.properties = properties;
    }

    @Override
    public String toolType() {
        return "RAG_MCP";
    }

    @Override
    public List<ToolEvidence> resolve(EvidenceRequest req) {
        if (req == null || !StringUtils.hasText(req.getSessionId()) || !StringUtils.hasText(req.getQuery())) {
            return List.of();
        }
        var doc = repository.findById(req.getSessionId()).orElse(null);
        if (doc == null) {
            return List.of();
        }
        int limit = Math.max(1, req.getLimit());
        List<ToolEvidence> out = new ArrayList<>();
        // 复用模式：只读会话命中；无命中也不为取证旁路再打 MCP。
        if (SessionRetrievalReuse.enabled(properties)) {
            if (SessionRetrievalReuse.hasCachedHits(doc)) {
                appendFromCached(doc, req, out, limit);
            }
            return out;
        }
        for (DocumentPanelItem x : rag.searchStatutesDual(req.getQuery(), List.of())) {
            out.add(evidence(req, "RAG", "statute-rag", x.getName(), x.getArticleNo(), x.getContent()));
            if (out.size() >= limit) {
                return out;
            }
        }
        for (DocumentPanelItem x : rag.searchCasesDual(req.getQuery(), List.of(), doc)) {
            out.add(evidence(req, "MCP", "case-mcp", x.getCaseNo(), x.getCourt(), x.getSummary()));
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    private static void appendFromCached(
            CaseAnalysisSessionDocument doc, EvidenceRequest req, List<ToolEvidence> out, int limit) {
        if (doc.getStatuteHits() != null) {
            for (DocumentPanelItem x : doc.getStatuteHits()) {
                if (x == null) {
                    continue;
                }
                out.add(evidence(req, "RAG", "statute-cache", x.getName(), x.getArticleNo(), x.getContent()));
                if (out.size() >= limit) {
                    return;
                }
            }
        }
        if (doc.getCaseHits() != null) {
            for (DocumentPanelItem x : doc.getCaseHits()) {
                if (x == null) {
                    continue;
                }
                out.add(evidence(req, "MCP", "case-cache", x.getCaseNo(), x.getCourt(), x.getSummary()));
                if (out.size() >= limit) {
                    return;
                }
            }
        }
    }

    private static ToolEvidence evidence(EvidenceRequest r, String type, String name, String id, String locator, String quote) {
        return ToolEvidence.builder().traceId(r.getTraceId()).nodeCode(r.getNodeCode()).toolType(type).toolName(name)
                .sourceId(sourceId(type, name, id)).locator(locator == null ? "" : locator)
                .quote(quote == null ? "" : quote.substring(0, Math.min(quote.length(), 500)))
                .factIds(r.getFactIds() == null ? List.of() : r.getFactIds()).score(1.0).build();
    }

    private static String sourceId(String type, String toolName, String rawId) {
        String value = StringUtils.hasText(rawId) ? rawId.trim() : toolName;
        if (!StringUtils.hasText(value)) {
            value = "unknown";
        }
        return type.toLowerCase() + ":" + value;
    }
}
