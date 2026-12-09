package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentPageIndexLine;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialPageView;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.util.StringUtils;

/**
 * P02 来源账本：附件数、页码锚点、付款期次、来源 ID。不含 OCR revision，便于 flag 开关对比。
 */
public record P02SourceLedger(
        List<String> attachmentIds,
        List<String> pageAnchors,
        List<String> paymentPhases,
        List<String> sourceIds) {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public int attachmentCount() {
        return attachmentIds == null ? 0 : attachmentIds.size();
    }

    public static P02SourceLedger from(List<AttachmentSyncPack> packs, MaterialArtifactQuery query) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        LinkedHashSet<String> phases = new LinkedHashSet<>();
        TreeSet<String> anchors = new TreeSet<>();
        TreeSet<String> sources = new TreeSet<>();
        if (packs != null) {
            for (AttachmentSyncPack pack : packs) {
                if (pack == null || !StringUtils.hasText(pack.getAttachmentId())) {
                    continue;
                }
                String attachmentId = pack.getAttachmentId().trim();
                ids.add(attachmentId);
                sources.add(attachmentId);
                collectPageIndex(pack, attachmentId, anchors);
                collectFactPack(pack.getFactPackJson(), attachmentId, phases, anchors, sources);
                collectOcrPages(query, attachmentId, anchors);
            }
        }
        return new P02SourceLedger(
                List.copyOf(ids),
                List.copyOf(anchors),
                List.copyOf(phases),
                List.copyOf(sources));
    }

    private static void collectPageIndex(AttachmentSyncPack pack, String attachmentId, Set<String> anchors) {
        List<AttachmentPageIndexLine> index = pack.getPageIndex();
        if (index == null) {
            return;
        }
        for (AttachmentPageIndexLine line : index) {
            if (line != null && line.getPage() != null && line.getPage() > 0) {
                anchors.add(attachmentId + ":p." + line.getPage());
            }
        }
    }

    private static void collectFactPack(
            String json,
            String attachmentId,
            Set<String> phases,
            Set<String> anchors,
            Set<String> sources) {
        if (!StringUtils.hasText(json)) {
            return;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode facts = root.path("facts");
            if (facts.isArray()) {
                for (JsonNode fact : facts) {
                    String factId = fact.path("factId").asText("");
                    if (StringUtils.hasText(factId)) {
                        sources.add(factId);
                    }
                    String phase = fact.path("payload").path("phase").asText("").trim();
                    if (StringUtils.hasText(phase)) {
                        phases.add(phase);
                    }
                    addPageRange(attachmentId, fact.path("pageFrom").asInt(0), fact.path("pageTo").asInt(0), anchors);
                }
            }
            JsonNode terms = root.path("transaction").path("paymentTerms");
            if (terms.isArray()) {
                for (JsonNode term : terms) {
                    String phase = term.path("phase").asText("").trim();
                    if (StringUtils.hasText(phase)) {
                        phases.add(phase);
                    }
                }
            }
        } catch (Exception ignored) {
            // 非 JSON 事实包不进入账本。
        }
    }

    private static void collectOcrPages(MaterialArtifactQuery query, String attachmentId, Set<String> anchors) {
        if (query == null) {
            return;
        }
        MaterialArtifact artifact = query.findLatest(attachmentId).orElse(null);
        if (artifact == null) {
            return;
        }
        for (MaterialPageView page : artifact.pages()) {
            if (page != null && page.pageNo() > 0 && StringUtils.hasText(page.text())) {
                anchors.add(attachmentId + ":p." + page.pageNo());
            }
        }
    }

    private static void addPageRange(String attachmentId, int pageFrom, int pageTo, Set<String> anchors) {
        if (pageFrom > 0) {
            anchors.add(attachmentId + ":p." + pageFrom);
        }
        if (pageTo > pageFrom && pageFrom > 0) {
            anchors.add(attachmentId + ":p." + pageFrom + "--" + pageTo);
        }
    }
}
