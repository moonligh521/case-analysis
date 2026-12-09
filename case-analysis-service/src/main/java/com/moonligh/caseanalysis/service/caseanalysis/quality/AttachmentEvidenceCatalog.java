package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentEvidenceRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 从 Sync 快照构建 AttachmentEvidenceRecord 列表，供 P03/P09/P11 统一消费。 */
@Component
public class AttachmentEvidenceCatalog {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public List<AttachmentEvidenceRecord> fromSync(CaseSyncSnapshot sync) {
        List<AttachmentEvidenceRecord> out = new ArrayList<>();
        if (sync == null) {
            return out;
        }
        if (sync.getAttachmentFactPacks() != null) {
            for (int i = 0; i < sync.getAttachmentFactPacks().size(); i++) {
                String pack = sync.getAttachmentFactPacks().get(i);
                String digest = sync.getAttachmentDigest() != null && i < sync.getAttachmentDigest().size()
                        ? sync.getAttachmentDigest().get(i) : "";
                String fileName = sync.getAttachmentFactPackNames() != null && i < sync.getAttachmentFactPackNames().size()
                        ? sync.getAttachmentFactPackNames().get(i) : null;
                out.add(fromPack(pack, digest, fileName));
            }
            return out;
        }
        if (sync.getAttachmentDigest() != null) {
            for (String digest : sync.getAttachmentDigest()) {
                String name = PaymentPhaseLedger.sourceOf(digest);
                if (StringUtils.hasText(name) && !"合同附件".equals(name)) {
                    out.add(AttachmentEvidenceRecord.builder()
                            .fileName(name)
                            .state("UNCONFIRMED")
                            .evidenceRole("已上传材料")
                            .build());
                }
            }
        }
        return out;
    }

    static AttachmentEvidenceRecord fromPack(String pack, String digest) {
        return fromPack(pack, digest, null);
    }

    static AttachmentEvidenceRecord fromPack(String pack, String digest, String knownFileName) {
        String fileName = StringUtils.hasText(knownFileName) ? knownFileName : PaymentPhaseLedger.sourceOf(digest);
        Set<String> factIds = new LinkedHashSet<>();
        Set<String> types = new LinkedHashSet<>();
        String attachmentId = "";
        List<AttachmentEvidenceRecord.PageRange> pages = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(pack);
            attachmentId = root.path("attachmentId").asText("");
            if (!StringUtils.hasText(fileName)) {
                fileName = root.path("fileName").asText("");
            }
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
                    int from = fact.path("pageFrom").asInt(0);
                    int to = fact.path("pageTo").asInt(from);
                    if (from > 0) {
                        pages.add(new AttachmentEvidenceRecord.PageRange(from, Math.max(from, to)));
                    }
                }
            }
        } catch (Exception ignored) {
            // digest 文件名仍可用于分类
        }
        if (!StringUtils.hasText(fileName) || "合同附件".equals(fileName)) {
            fileName = "附件";
        }
        String role;
        String state = factIds.isEmpty() ? "UNCONFIRMED" : "CONFIRMED_FACTS_READY";
        List<String> gaps = new ArrayList<>();
        String partyMapping = "UNPROVEN";
        String projectMapping = "UNPROVEN";
        List<String> usableFor = new ArrayList<>();
        List<String> prohibitedFor = new ArrayList<>();
        String n = fileName;
        if (n.contains("酒泉")) {
            role = "辅助验收材料，待核验与合同及项目方关系";
            state = "CONFIRMED_NEEDS_REVIEW";
            gaps.add("需核验与采购合同、项目方主体的关联性");
            usableFor.add("辅助核验履约");
            prohibitedFor.add("直接证明本案终验合格");
            prohibitedFor.add("直接证明付款条件成就");
        } else if (n.contains("催款")) {
            role = "付款/欠款线索";
            usableFor.add("核对当事人主张");
            prohibitedFor.add("直接证明欠款金额已确认");
        } else if (types.contains("ACCEPTANCE") || n.contains("验收")) {
            role = "到货验收依据";
            usableFor.add("核验到货或验收事实");
        } else if (types.contains("PAYMENT") || n.contains("合同")) {
            role = "合同及付款依据";
            partyMapping = "PROVEN";
            projectMapping = "PROVEN";
            usableFor.add("核验合同条款及付款条件");
        } else {
            role = "已上传材料";
        }
        return AttachmentEvidenceRecord.builder()
                .attachmentId(attachmentId)
                .fileName(fileName)
                .confirmedVersion(1)
                .state(state)
                .factIds(factIds)
                .pageRanges(pages)
                .documentType(types.contains("PAYMENT") ? "CONTRACT" : types.contains("ACCEPTANCE") ? "ACCEPTANCE" : "")
                .consumedBy(List.of("SYNC"))
                .evidenceRole(role)
                .partyMappingStatus(partyMapping)
                .projectMappingStatus(projectMapping)
                .usableFor(usableFor)
                .prohibitedFor(prohibitedFor)
                .verificationGaps(gaps)
                .build();
    }
}
