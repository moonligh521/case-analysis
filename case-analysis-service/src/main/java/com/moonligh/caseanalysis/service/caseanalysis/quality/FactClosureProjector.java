package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessItem;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessReport;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentEvidenceRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactClosure;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 将完整度报告 + 附件 OCR/文件名命中投影为 FactClosure（不新增模型调用）。
 */
@Component
@RequiredArgsConstructor
public class FactClosureProjector {

    private final AttachmentEvidenceCatalog attachmentEvidenceCatalog;
    private final ContractAdmissionProfileFactory profileFactory;

    public List<FactClosure> project(
            CaseAnalysisSessionDocument doc,
            CaseOrganizeSnapshot organize,
            FactCompletenessReport completeness,
            Collection<EvidenceFact> graphFacts) {
        return project(doc == null ? null : doc.getSync(), organize, completeness, graphFacts);
    }

    public List<FactClosure> project(
            CaseSyncSnapshot sync,
            CaseOrganizeSnapshot organize,
            FactCompletenessReport completeness,
            Collection<EvidenceFact> graphFacts) {
        ContractAdmissionProfileFactory.Profile profile = profileFactory.resolve(organize);
        List<AttachmentEvidenceRecord> records =
                attachmentEvidenceCatalog == null ? List.of() : attachmentEvidenceCatalog.fromSync(sync);
        Map<String, FactCompletenessItem> byKey = indexCompleteness(completeness);
        String corpus = buildCorpus(sync, organize, records);

        List<FactClosure> out = new ArrayList<>();
        for (ContractAdmissionProfileFactory.RequiredFactSpec spec : profile.requiredFacts()) {
            FactCompletenessItem item = byKey.get(spec.factKey());
            List<String> hits = synonymHits(corpus, spec.synonyms());
            boolean extracted =
                    item != null
                            && ("COMPLETE".equalsIgnoreCase(item.getStatus())
                                    || "PARTIAL".equalsIgnoreCase(item.getStatus()));
            boolean materialHit = !hits.isEmpty() || attachmentNameHit(records, spec);
            FactClosureState state = mapState(item, extracted, materialHit, spec);
            EvidenceAvailability availability = mapAvailability(state, extracted, materialHit, item);
            FactClosure closure = FactClosure.builder()
                    .factKey(spec.factKey())
                    .state(state)
                    .requiredForAdmission(true)
                    .sourceIds(item == null || item.getFactIds() == null ? List.of() : new ArrayList<>(item.getFactIds()))
                    .materialArtifactIds(materialIds(records, hits))
                    .pageRefs(new ArrayList<>(hits.stream().limit(8).toList()))
                    .availability(availability)
                    .diagnosticHits(new ArrayList<>(hits.stream().limit(12).toList()))
                    .blockingReason(blockingReason(state, availability, spec))
                    .requiredMaterialHint(spec.materialHint())
                    .minAcceptableState(spec.minAcceptable().name())
                    .build();
            out.add(closure);
        }
        return out;
    }

    private static FactClosureState mapState(
            FactCompletenessItem item,
            boolean extracted,
            boolean materialHit,
            ContractAdmissionProfileFactory.RequiredFactSpec spec) {
        if (item != null && "COMPLETE".equalsIgnoreCase(item.getStatus())) {
            return FactClosureState.PROVEN;
        }
        if (extracted) {
            // PARTIAL：有抽取但未闭环 → 主张级或待核
            if (spec.minAcceptable() == FactClosureState.CLAIMED) {
                return FactClosureState.CLAIMED;
            }
            return FactClosureState.TO_BE_VERIFIED;
        }
        if (materialHit) {
            return FactClosureState.TO_BE_VERIFIED;
        }
        return FactClosureState.MISSING;
    }

    private static EvidenceAvailability mapAvailability(
            FactClosureState state, boolean extracted, boolean materialHit, FactCompletenessItem item) {
        if (state == FactClosureState.PROVEN || (extracted && materialHit)) {
            return EvidenceAvailability.PRESENT_AND_EXTRACTED;
        }
        if (materialHit && !extracted) {
            return EvidenceAvailability.PRESENT_BUT_NOT_EXTRACTED;
        }
        if (item != null && "PARTIAL".equalsIgnoreCase(item.getStatus())) {
            return EvidenceAvailability.PRESENT_AND_EXTRACTED;
        }
        return EvidenceAvailability.MATERIAL_NOT_PROVIDED;
    }

    private static String blockingReason(
            FactClosureState state,
            EvidenceAvailability availability,
            ContractAdmissionProfileFactory.RequiredFactSpec spec) {
        if (meets(state, spec.minAcceptable())) {
            return null;
        }
        if (availability == EvidenceAvailability.PRESENT_BUT_NOT_EXTRACTED) {
            return spec.factKey() + " 材料已出现但未进入 FactPack，应重抽取/人工标注，勿重复上传";
        }
        if (availability == EvidenceAvailability.MATERIAL_NOT_PROVIDED) {
            return spec.factKey() + " 未见可用材料：" + spec.materialHint();
        }
        return spec.factKey() + " 状态=" + state + "，最低要求=" + spec.minAcceptable();
    }

    static boolean meets(FactClosureState actual, FactClosureState min) {
        if (actual == null || min == null) {
            return false;
        }
        return rank(actual) >= rank(min);
    }

    private static int rank(FactClosureState s) {
        return switch (s) {
            case PROVEN -> 3;
            case CLAIMED -> 2;
            case TO_BE_VERIFIED -> 1;
            case MISSING -> 0;
        };
    }

    private static Map<String, FactCompletenessItem> indexCompleteness(FactCompletenessReport report) {
        Map<String, FactCompletenessItem> map = new LinkedHashMap<>();
        if (report == null || report.getItems() == null) {
            return map;
        }
        for (FactCompletenessItem item : report.getItems()) {
            if (item != null && StringUtils.hasText(item.getKey())) {
                map.put(item.getKey().trim().toUpperCase(Locale.ROOT), item);
                map.putIfAbsent(item.getKey().trim(), item);
            }
        }
        // 兼容 PARTIES → PARTY
        if (map.containsKey("PARTIES") && !map.containsKey("PARTY")) {
            map.put("PARTY", map.get("PARTIES"));
        }
        return map;
    }

    private static String buildCorpus(
            CaseSyncSnapshot sync, CaseOrganizeSnapshot organize, List<AttachmentEvidenceRecord> records) {
        StringBuilder sb = new StringBuilder(8192);
        if (sync != null && StringUtils.hasText(sync.getSummary())) {
            sb.append(sync.getSummary()).append('\n');
        }
        if (organize != null && organize.getFacts() != null) {
            for (String f : organize.getFacts()) {
                if (StringUtils.hasText(f)) {
                    sb.append(f).append('\n');
                }
            }
        }
        if (records != null) {
            for (AttachmentEvidenceRecord r : records) {
                if (r == null) {
                    continue;
                }
                if (StringUtils.hasText(r.getFileName())) {
                    sb.append(r.getFileName()).append('\n');
                }
                if (StringUtils.hasText(r.getDocumentType())) {
                    sb.append(r.getDocumentType()).append('\n');
                }
            }
        }
        if (sync != null && sync.getAttachmentFactPacks() != null) {
            for (String pack : sync.getAttachmentFactPacks()) {
                if (StringUtils.hasText(pack)) {
                    sb.append(pack).append('\n');
                }
            }
        }
        if (sync != null && sync.getAttachmentFactPackNames() != null) {
            for (String name : sync.getAttachmentFactPackNames()) {
                if (StringUtils.hasText(name)) {
                    sb.append(name).append('\n');
                }
            }
        }
        if (sync != null && sync.getAttachmentDigest() != null) {
            for (String d : sync.getAttachmentDigest()) {
                if (StringUtils.hasText(d)) {
                    sb.append(d).append('\n');
                }
            }
        }
        String text = sb.toString();
        if (text.length() > 2_000_000) {
            return text.substring(0, 2_000_000);
        }
        return text;
    }

    private static List<String> synonymHits(String corpus, List<String> synonyms) {
        List<String> hits = new ArrayList<>();
        if (!StringUtils.hasText(corpus) || synonyms == null) {
            return hits;
        }
        for (String s : synonyms) {
            if (StringUtils.hasText(s) && corpus.contains(s)) {
                hits.add(s);
            }
        }
        return hits;
    }

    private static boolean attachmentNameHit(
            List<AttachmentEvidenceRecord> records, ContractAdmissionProfileFactory.RequiredFactSpec spec) {
        if (records == null || spec == null || spec.synonyms() == null) {
            return false;
        }
        for (AttachmentEvidenceRecord r : records) {
            if (r == null || !StringUtils.hasText(r.getFileName())) {
                continue;
            }
            String name = r.getFileName();
            for (String s : spec.synonyms()) {
                if (StringUtils.hasText(s) && name.contains(s)) {
                    return true;
                }
            }
            if ("BREACH".equals(spec.factKey())
                    && (name.contains("催款") || name.contains("催要") || name.contains("逾期"))) {
                return true;
            }
            if ("PERFORMANCE".equals(spec.factKey())
                    && (name.contains("验收") || name.contains("转账") || name.contains("交付"))) {
                return true;
            }
            if ("PAYMENT_PLAN".equals(spec.factKey()) && (name.contains("合同") || name.contains("欠条"))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> materialIds(List<AttachmentEvidenceRecord> records, List<String> hits) {
        List<String> ids = new ArrayList<>();
        if (records == null) {
            return ids;
        }
        for (AttachmentEvidenceRecord r : records) {
            if (r == null || !StringUtils.hasText(r.getAttachmentId())) {
                continue;
            }
            String name = r.getFileName() == null ? "" : r.getFileName();
            boolean hit = hits != null && hits.stream().anyMatch(name::contains);
            if (hit || name.contains("催款") || name.contains("催要") || name.contains("验收") || name.contains("转账")) {
                ids.add(r.getAttachmentId());
            }
        }
        return ids;
    }
}
