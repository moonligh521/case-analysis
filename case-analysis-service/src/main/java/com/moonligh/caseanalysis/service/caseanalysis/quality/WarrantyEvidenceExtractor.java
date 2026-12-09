package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class WarrantyEvidenceExtractor implements ContractEvidenceExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public boolean supports(Set<ContractCapability> capabilities) {
        return capabilities.contains(ContractCapability.WARRANTY_OR_RETENTION)
                || capabilities.contains(ContractCapability.GENERIC_CONTRACT);
    }

    @Override
    public List<EvidenceFact> extract(CaseSyncSnapshot sync) {
        List<EvidenceFact> out = new ArrayList<>();
        if (sync == null || sync.getAttachmentFactPacks() == null) {
            return out;
        }
        for (int i = 0; i < sync.getAttachmentFactPacks().size(); i++) {
            String pack = sync.getAttachmentFactPacks().get(i);
            String materialName = AcceptanceEvidenceExtractor.materialName(sync, i);
            try {
                JsonNode root = MAPPER.readTree(pack);
                JsonNode facts = root.path("facts");
                if (facts.isArray()) {
                    for (JsonNode fact : facts) {
                        String type = fact.path("type").asText("").toUpperCase();
                        String quote = fact.path("quote").asText("");
                        if (!"WARRANTY".equals(type) && !quote.contains("质保")) {
                            continue;
                        }
                        String text = StringUtils.hasText(quote) ? quote : fact.path("payload").toString();
                        out.add(new EvidenceFact(
                                "WARRANTY",
                                text.contains("质保金") ? "质保金条款：" + AcceptanceEvidenceExtractor.truncate(text)
                                        : "质保条款：" + AcceptanceEvidenceExtractor.truncate(text),
                                materialName,
                                fact.path("factId").asText(""),
                                AcceptanceEvidenceExtractor.pageOf(fact),
                                "CONFIRMED").truncated());
                    }
                }
            } catch (Exception ignored) {
                // skip
            }
        }
        return out;
    }

    @Override
    public List<PendingCheck> pendingChecks(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        return List.of();
    }
}
