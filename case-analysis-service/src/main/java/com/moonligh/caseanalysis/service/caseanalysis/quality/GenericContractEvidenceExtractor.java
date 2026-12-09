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
class GenericContractEvidenceExtractor implements ContractEvidenceExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Set<String> SKIP_TYPES = Set.of(
            "UNKNOWN", "TITLE", "HEADER", "PAGE", "OTHER", "ACCEPTANCE", "PAYMENT", "WARRANTY");

    @Override
    public boolean supports(Set<ContractCapability> capabilities) {
        return capabilities.contains(ContractCapability.GENERIC_CONTRACT)
                || capabilities.contains(ContractCapability.SETTLEMENT_OR_RECONCILIATION)
                || capabilities.contains(ContractCapability.CHANGE_OR_SUPPLEMENT);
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
                if (!facts.isArray()) {
                    continue;
                }
                String packText = buildPackText(facts);
                for (JsonNode fact : facts) {
                    String type = fact.path("type").asText("").toUpperCase();
                    if ("PAYMENT".equals(type) || "ACCEPTANCE".equals(type) || "WARRANTY".equals(type)) {
                        continue;
                    }
                    String quote = fact.path("quote").asText("");
                    if (!StringUtils.hasText(quote)) {
                        continue;
                    }
                    String clean = P03FactTextPolicy.stripAttachmentChrome(quote);
                    if (!P03FactTextPolicy.isMeaningfulEvidence(clean)) {
                        continue;
                    }
                    if (P03FactTextPolicy.isWeakAcceptanceLabel(clean)) {
                        continue;
                    }
                    String searchable = AcceptanceEvidenceExtractor.searchableText(fact);
                    if (AcceptanceEvidenceExtractor.isRectificationRisk(searchable, materialName, packText)) {
                        continue;
                    }
                    if (!shouldIncludeType(type, clean)) {
                        continue;
                    }
                    String mapped = mapType(type, clean);
                    out.add(new EvidenceFact(
                            mapped,
                            AcceptanceEvidenceExtractor.truncate(clean),
                            materialName,
                            fact.path("factId").asText(""),
                            AcceptanceEvidenceExtractor.pageOf(fact),
                            "CONFIRMED").truncated());
                }
            } catch (Exception ignored) {
                // skip
            }
        }
        return out;
    }

    private static String buildPackText(JsonNode facts) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode fact : facts) {
            sb.append(AcceptanceEvidenceExtractor.searchableText(fact)).append(' ');
        }
        return sb.toString();
    }

    private static boolean shouldIncludeType(String type, String clean) {
        if (!StringUtils.hasText(type) || SKIP_TYPES.contains(type)) {
            return P03FactTextPolicy.hasBusinessSignal(clean);
        }
        return true;
    }

    private static String mapType(String type, String quote) {
        if ("DELIVERY".equals(type) || "PERFORMANCE".equals(type)) {
            return "PERFORMANCE";
        }
        if (quote.contains("补充协议") || quote.contains("变更")) {
            return "CONTRACT";
        }
        return StringUtils.hasText(type) && !SKIP_TYPES.contains(type) ? type : "CONTRACT";
    }

    @Override
    public List<PendingCheck> pendingChecks(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        List<PendingCheck> out = new ArrayList<>();
        boolean hasChange = facts.stream().anyMatch(f -> f.text() != null && f.text().contains("补充协议"));
        if (hasChange) {
            out.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.CONTRACT_CHANGE,
                    "CONTRACT",
                    "待核：补充协议/变更单是否变更主合同条款",
                    "影响主合同条款及付款条件认定",
                    "GenericContractEvidenceExtractor"));
        }
        return out;
    }
}
