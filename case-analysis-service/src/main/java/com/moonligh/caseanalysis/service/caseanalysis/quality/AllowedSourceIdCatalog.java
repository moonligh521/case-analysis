package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.StringUtils;

/** 本轮成果允许引用的 sourceId 全集：tool trace + 材料 factId + 检索 hit。 */
public final class AllowedSourceIdCatalog {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AllowedSourceIdCatalog() {}

    public static Set<String> from(CaseAnalysisSessionDocument doc) {
        return from(doc, null, null, null);
    }

    public static Set<String> from(
            CaseAnalysisSessionDocument doc,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            CaseAnalysisContext ctx) {
        Set<String> ids = new LinkedHashSet<>();
        // 结果生成已冻结快照时，P11 必须优先审计同一版本，不能再从后续更新的
        // session 临时字段拼装白名单。
        if (doc != null && doc.getEvidenceSnapshot() != null && doc.getEvidenceSnapshot().getEvidence() != null) {
            doc.getEvidenceSnapshot().getEvidence().forEach(ref -> {
                if (ref != null) add(ref.getEvidenceId(), ids);
            });
        }
        collectAttachmentAndFactIds(doc, ids);
        collectFromNodeRuns(doc, ids);
        if (doc != null && doc.getOrganize() != null && doc.getOrganize().getPaymentPhases() != null) {
            for (ContractPaymentPhase phase : doc.getOrganize().getPaymentPhases()) {
                if (phase == null || phase.getEvidenceFactIds() == null) {
                    continue;
                }
                for (String factId : phase.getEvidenceFactIds()) {
                    if (StringUtils.hasText(factId)) {
                        ids.add(factId.trim());
                    }
                }
            }
        }
        addHits(statuteHits, ids, "law");
        addHits(caseHits, ids, "case");
        if (ctx != null) {
            addHits(ctx.getStatuteHits(), ids, "law");
            addHits(ctx.getCaseHits(), ids, "case");
        }
        if (doc != null) {
            addHits(doc.getStatuteHits(), ids, "law");
            addHits(doc.getCaseHits(), ids, "case");
            addHits(doc.getJudgmentCaseHits(), ids, "case");
        }
        return ids;
    }

    /** attachmentId 与 factId 属于本轮原始证据，不依赖节点 toolEvidence 是否保留。 */
    private static void collectAttachmentAndFactIds(CaseAnalysisSessionDocument doc, Set<String> ids) {
        if (doc == null || doc.getSync() == null || doc.getSync().getAttachmentFactPacks() == null) return;
        for (String pack : doc.getSync().getAttachmentFactPacks()) {
            try {
                JsonNode root = MAPPER.readTree(pack);
                add(root.path("attachmentId").asText(""), ids);
                for (JsonNode fact : root.path("facts")) add(fact.path("factId").asText(""), ids);
            } catch (Exception ignored) {
                // 历史包无法解析时仍由 node trace / payment fact ids 兜底。
            }
        }
    }

    private static void add(String value, Set<String> ids) {
        if (StringUtils.hasText(value)) ids.add(value.trim());
    }

    private static void collectFromNodeRuns(CaseAnalysisSessionDocument doc, Set<String> ids) {
        if (doc == null || doc.getNodeRuns() == null) {
            return;
        }
        doc.getNodeRuns().forEach(run -> {
            if (run == null || run.getMeta() == null || !(run.getMeta().get("toolEvidence") instanceof List<?> trace)) {
                return;
            }
            for (Object item : trace) {
                if (!(item instanceof java.util.Map<?, ?> map)) {
                    continue;
                }
                Object sourceId = map.get("sourceId");
                if (sourceId != null && StringUtils.hasText(String.valueOf(sourceId))) {
                    ids.add(String.valueOf(sourceId).trim());
                }
                Object factIds = map.get("factIds");
                if (factIds instanceof List<?> list) {
                    for (Object id : list) {
                        if (id != null && StringUtils.hasText(String.valueOf(id))) {
                            ids.add(String.valueOf(id).trim());
                        }
                    }
                }
            }
        });
    }

    private static void addHits(List<DocumentPanelItem> hits, Set<String> ids, String kind) {
        if (hits == null) {
            return;
        }
        for (int i = 0; i < hits.size(); i++) {
            DocumentPanelItem hit = hits.get(i);
            if (hit == null) {
                continue;
            }
            if (StringUtils.hasText(hit.getRetrievalHitId())) {
                ids.add(hit.getRetrievalHitId().trim());
            }
            if (StringUtils.hasText(hit.getCaseNo())) {
                ids.add("case:" + hit.getCaseNo().trim());
            }
        }
    }
}
