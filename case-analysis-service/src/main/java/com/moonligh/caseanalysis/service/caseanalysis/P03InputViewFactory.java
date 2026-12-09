package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentDigestBuilder;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 构造单次 P03 使用的局部冻结视图，不改写持久化 sync。 */
@Component
public class P03InputViewFactory {

    private final ObjectMapper objectMapper;

    public P03InputViewFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public CaseSyncSnapshot create(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getStandaloneInputPack() == null) {
            throw new IllegalStateException("P02_NOT_READY: STEP1_NEXT 尚未冻结独立输入包");
        }
        return create(doc.getStandaloneInputPack());
    }

    public CaseSyncSnapshot create(com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack pack) {
        if (pack == null) {
            throw new IllegalArgumentException("standaloneInputPack required");
        }
        CaseSyncSnapshot view = new CaseSyncSnapshot();
        view.setSummary(pack.summary());
        view.setAnalysisFocus(pack.analysisFocus());
        view.setOurRole(pack.ourRole());
        view.setGoal(pack.goal());
        view.setCourt(pack.court());
        view.setJudge(pack.judge());
        view.setCaseReadiness(pack.p02Readiness());
        view.setCaseMissingThemes(pack.missingThemes());
        view.setCaseQualityWarnings(pack.warnings());
        List<MaterialArtifactEntry> included = includedArtifacts(pack.artifacts());
        List<String> digests = boundedDigests(included);
        view.setAttachmentDigest(digests);
        List<String> factPacks = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < included.size(); i++) {
            MaterialArtifactEntry artifact = included.get(i);
            String fileName = fileName(pack, artifact.attachmentId());
            factPacks.add(fullFactPack(
                    artifact.attachmentId(), fileName,
                    factsForAttachment(pack.materialFacts(), artifact.attachmentId(), included.get(0).attachmentId())));
            names.add(fileName);
        }
        view.setAttachmentFactPacks(factPacks);
        view.setAttachmentFactPackNames(names);
        return view;
    }

    private static List<MaterialArtifactEntry> includedArtifacts(List<MaterialArtifactEntry> artifacts) {
        return artifacts == null
                ? List.of()
                : artifacts.stream()
                        .filter(java.util.Objects::nonNull)
                        .filter(entry -> !entry.excluded())
                        .toList();
    }

    private List<String> boundedDigests(List<MaterialArtifactEntry> included) {
        List<String> out = new ArrayList<>(included.size());
        int remaining = AttachmentDigestBuilder.TOTAL_MAX;
        for (MaterialArtifactEntry entry : included) {
            String candidate = renderDigest(entry);
            if (remaining <= 0) {
                out.add("");
                continue;
            }
            String bounded = candidate.length() <= remaining
                    ? candidate
                    : candidate.substring(0, remaining);
            out.add(bounded);
            remaining -= bounded.length();
        }
        return out;
    }

    private String renderDigest(MaterialArtifactEntry entry) {
        String text = entry.confirmedText();
        if (text.startsWith("【")) {
            return text.length() <= AttachmentDigestBuilder.PER_ITEM_MAX
                    ? text
                    : text.substring(0, AttachmentDigestBuilder.PER_ITEM_MAX);
        }
        SyncRunReq req = new SyncRunReq();
        AttachmentSyncPack item = new AttachmentSyncPack();
        item.setAttachmentId(entry.attachmentId());
        item.setFileName(StringUtils.hasText(entry.fileName()) ? entry.fileName() : entry.attachmentId());
        item.setBody(text);
        item.setSource("CONFIRMED_EXCERPT");
        req.setAttachmentPacks(List.of(item));
        List<String> rendered = AttachmentDigestBuilder.build(req);
        return rendered.isEmpty() ? "" : rendered.get(0);
    }

    private List<Map<String, Object>> factsForAttachment(
            List<CaseMaterialFactSet.CaseMaterialFact> facts,
            String attachmentId,
            String fallbackAttachmentId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (CaseMaterialFactSet.CaseMaterialFact fact : facts == null ? List.<CaseMaterialFactSet.CaseMaterialFact>of() : facts) {
            if (fact == null) continue;
            List<CaseMaterialFactSet.EvidenceRef> evidence = fact.evidenceRefs() == null
                    ? List.of()
                    : fact.evidenceRefs().stream()
                            .filter(java.util.Objects::nonNull)
                            .filter(ref -> attachmentId.equals(ref.attachmentId()))
                            .toList();
            if (evidence.isEmpty() && !(fact.evidenceRefs() == null || fact.evidenceRefs().isEmpty())
                    || evidence.isEmpty() && !attachmentId.equals(fallbackAttachmentId)) {
                continue;
            }
            CaseMaterialFactSet.EvidenceRef anchor = evidence.isEmpty() ? null : evidence.get(0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("factId", fact.caseFactId());
            item.put("type", fact.type());
            item.put("normalizedKey", fact.normalizedKey());
            item.put("quote", anchor == null ? "" : anchor.quote());
            item.put("pageFrom", anchor == null ? 0 : anchor.pageFrom());
            item.put("pageTo", anchor == null ? 0 : anchor.pageTo());
            item.put("confidence", anchor == null ? null : anchor.confidence());
            item.put("payload", fact.payload());
            item.put("evidenceRefs", fact.evidenceRefs() == null ? List.of() : fact.evidenceRefs());
            out.add(item);
        }
        return out;
    }

    private String fileName(
            com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack pack,
            String attachmentId) {
        String fromArtifact = pack.artifacts().stream()
                .filter(java.util.Objects::nonNull)
                .filter(entry -> attachmentId.equals(entry.attachmentId()))
                .map(MaterialArtifactEntry::fileName)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse("");
        if (StringUtils.hasText(fromArtifact)) {
            return fromArtifact;
        }
        return pack.sourceRefs().stream()
                .filter(java.util.Objects::nonNull)
                .filter(ref -> attachmentId.equals(ref.attachmentId()))
                .map(ref -> ref.fileName())
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(attachmentId);
    }

    private String fullFactPack(String attachmentId, String fileName, Object facts) {
        try {
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("attachmentId", attachmentId);
            root.put("fileName", fileName);
            root.put("facts", facts);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException("冻结材料事实序列化失败", e);
        }
    }
}
