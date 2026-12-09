package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentEvidenceRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 已确认附件的消费账本：决定 P09 已具备 / 待核验 / 待收集，禁止把已上传材料写成待收集。
 */
public final class AttachmentConsumptionLedger {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record Entry(
            String attachmentId,
            String fileName,
            Set<String> factIds,
            Set<String> factTypes,
            String evidenceRole,
            String classification,
            String verificationGaps) {}

    private final List<Entry> entries;

    private AttachmentConsumptionLedger(List<Entry> entries) {
        this.entries = entries;
    }

    public List<Entry> entries() {
        return entries;
    }

    public static AttachmentConsumptionLedger from(CaseSyncSnapshot sync) {
        return fromCatalog(new AttachmentEvidenceCatalog().fromSync(sync));
    }

    public static AttachmentConsumptionLedger fromCatalog(List<AttachmentEvidenceRecord> records) {
        List<Entry> out = new ArrayList<>();
        if (records == null) {
            return new AttachmentConsumptionLedger(out);
        }
        for (AttachmentEvidenceRecord record : records) {
            if (record == null || !StringUtils.hasText(record.getFileName())) {
                continue;
            }
            out.add(entry(
                    record.getAttachmentId(),
                    record.getFileName(),
                    record.getFactIds() == null ? Set.of() : record.getFactIds(),
                    factTypes(record)));
        }
        return new AttachmentConsumptionLedger(out);
    }

    private static Set<String> factTypes(AttachmentEvidenceRecord record) {
        Set<String> types = new LinkedHashSet<>();
        if ("CONTRACT".equals(record.getDocumentType())) {
            types.add("PAYMENT");
        }
        if ("ACCEPTANCE".equals(record.getDocumentType())) {
            types.add("ACCEPTANCE");
        }
        return types;
    }

    /** @deprecated 内部仍保留 digest 回退 */
    static AttachmentConsumptionLedger legacyFrom(CaseSyncSnapshot sync) {
        List<Entry> out = new ArrayList<>();
        if (sync == null || sync.getAttachmentFactPacks() == null) {
            if (sync != null && sync.getAttachmentDigest() != null) {
                for (String digest : sync.getAttachmentDigest()) {
                    String name = PaymentPhaseLedger.sourceOf(digest);
                    if (StringUtils.hasText(name) && !"合同附件".equals(name)) {
                        out.add(entry("", name, Set.of(), Set.of()));
                    }
                }
            }
            return new AttachmentConsumptionLedger(out);
        }
        for (int i = 0; i < sync.getAttachmentFactPacks().size(); i++) {
            String pack = sync.getAttachmentFactPacks().get(i);
            String digest = sync.getAttachmentDigest() != null && i < sync.getAttachmentDigest().size()
                    ? sync.getAttachmentDigest().get(i) : "";
            String fileName = PaymentPhaseLedger.sourceOf(digest);
            Set<String> factIds = new LinkedHashSet<>();
            Set<String> types = new LinkedHashSet<>();
            String attachmentId = "";
            try {
                JsonNode root = MAPPER.readTree(pack);
                attachmentId = root.path("attachmentId").asText("");
                JsonNode facts = root.path("facts");
                if (facts.isArray()) {
                    for (JsonNode fact : facts) {
                        String id = fact.path("factId").asText("");
                        String type = fact.path("type").asText("");
                        if (StringUtils.hasText(id)) {
                            factIds.add(id);
                        }
                        if (StringUtils.hasText(type)) {
                            types.add(type.toUpperCase(Locale.ROOT));
                        }
                    }
                }
            } catch (Exception ignored) {
                // digest 文件名仍可用于分类
            }
            if (!StringUtils.hasText(fileName) || "合同附件".equals(fileName)) {
                fileName = fallbackName(pack, i);
            }
            out.add(entry(attachmentId, fileName, factIds, types));
        }
        return new AttachmentConsumptionLedger(out);
    }

    /** 把已上传且产生相关事实的材料写入已具备；酒泉验收单标待核验；催款表作欠款线索。 */
    public void seedEvidence(CaseAnalysisResults.EvidenceBlock evidence) {
        if (evidence == null) {
            return;
        }
        List<Map<String, Object>> existing = evidence.getExisting() == null ? new ArrayList<>() : new ArrayList<>(evidence.getExisting());
        List<Map<String, Object>> toCollect = evidence.getToCollect() == null ? new ArrayList<>() : new ArrayList<>(evidence.getToCollect());
        Set<String> allowed = new LinkedHashSet<>();
        for (Entry e : entries) {
            allowed.add(EvidenceAttachmentGate.normalize(e.fileName()));
        }
        List<Map<String, Object>> stillCollect = new ArrayList<>();
        for (Map<String, Object> row : toCollect) {
            String name = str(row.get("name"));
            if (EvidenceAttachmentGate.matchesUpload(name, allowed)) {
                Map<String, Object> copy = new LinkedHashMap<>(row);
                copy.put("purpose", str(copy.get("purpose")) + "（已上传，已改列入已具备证据）");
                existing.add(copy);
            } else {
                stillCollect.add(row);
            }
        }
        for (Entry e : entries) {
            if (!shouldListAsExisting(e)) {
                continue;
            }
            if (alreadyListed(existing, e.fileName())) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", e.fileName());
            if (StringUtils.hasText(e.attachmentId())) {
                row.put("attachmentId", e.attachmentId());
            }
            row.put("purpose", e.evidenceRole());
            if ("待核验".equals(e.classification()) && StringUtils.hasText(e.verificationGaps())) {
                row.put("note", e.verificationGaps());
            }
            existing.add(row);
        }
        evidence.setExisting(existing);
        evidence.setToCollect(stillCollect);
    }

    public boolean uploadedListedAsToCollect(CaseAnalysisResults.EvidenceBlock evidence) {
        if (evidence == null || evidence.getToCollect() == null) {
            return false;
        }
        Set<String> allowed = new LinkedHashSet<>();
        for (Entry e : entries) {
            allowed.add(EvidenceAttachmentGate.normalize(e.fileName()));
        }
        for (Map<String, Object> row : evidence.getToCollect()) {
            if (EvidenceAttachmentGate.matchesUpload(str(row.get("name")), allowed)) {
                return true;
            }
        }
        return false;
    }

    static Entry entry(String id, String fileName, Set<String> factIds, Set<String> types) {
        String role;
        String classification = "已具备证据";
        String gaps = "";
        String n = fileName == null ? "" : fileName;
        if (n.contains("酒泉")) {
            role = "辅助验收材料，待核验与合同及项目方关系";
            classification = "待核验";
            gaps = "需核验与采购合同、项目方主体的关联性";
        } else if (n.contains("催款")) {
            role = "付款/欠款线索";
        } else if (types.contains("ACCEPTANCE") || n.contains("验收")) {
            role = "到货验收依据";
        } else if (types.contains("PAYMENT") || n.contains("合同")) {
            role = "合同及付款依据";
        } else {
            role = "已上传材料";
        }
        if (factIds.isEmpty() && !n.contains("催款") && !n.contains("验收") && !n.contains("合同")) {
            classification = "待收集";
        }
        return new Entry(id, fileName, factIds, types, role, classification, gaps);
    }

    private static boolean shouldListAsExisting(Entry e) {
        return e != null && StringUtils.hasText(e.fileName()) && !"待收集".equals(e.classification());
    }

    private static boolean alreadyListed(List<Map<String, Object>> existing, String fileName) {
        Set<String> allowed = Set.of(EvidenceAttachmentGate.normalize(fileName));
        for (Map<String, Object> row : existing) {
            if (EvidenceAttachmentGate.matchesUpload(str(row.get("name")), allowed)) {
                return true;
            }
        }
        return false;
    }

    private static String fallbackName(String pack, int index) {
        return "附件" + (index + 1);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
