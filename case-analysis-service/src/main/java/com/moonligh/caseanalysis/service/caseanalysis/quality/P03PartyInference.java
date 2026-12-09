package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** P03 降级路径：从用户概要/材料 PARTY 事实推断当事人，避免空壳梳理被 OutputGuard 拒绝。 */
final class P03PartyInference {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern AGENT_PLAINTIFF = Pattern.compile("代理\\s*([^，。；\\s]{2,24}?公司)");
    private static final Pattern COUNTERPARTY = Pattern.compile("与\\s*([^，。；\\s]{2,24}?公司)\\s*签订");
    private static final Pattern PARTY_A = Pattern.compile("甲\\s*方[：:]\\s*([^，。；\\n]{2,32})");
    private static final Pattern PARTY_B = Pattern.compile("乙\\s*方[：:]\\s*([^，。；\\n]{2,32})");

    private P03PartyInference() {}

    static void apply(CaseOrganizeSnapshot snap, CaseSyncSnapshot sync) {
        if (snap == null) {
            return;
        }
        LinkedHashSet<String> plaintiffs = new LinkedHashSet<>(nonEmpty(snap.getPlaintiffs()));
        LinkedHashSet<String> defendants = new LinkedHashSet<>(nonEmpty(snap.getDefendants()));
        if (sync != null) {
            inferFromSummary(sync.getSummary(), plaintiffs, defendants);
            inferFromFactPacks(sync.getAttachmentFactPacks(), plaintiffs, defendants);
        }
        snap.setPlaintiffs(cleanParties(new ArrayList<>(plaintiffs)));
        snap.setDefendants(cleanParties(new ArrayList<>(defendants)));
    }

    private static List<String> nonEmpty(List<String> in) {
        if (in == null || in.isEmpty()) {
            return List.of();
        }
        return in;
    }

    private static void inferFromSummary(String summary, Set<String> plaintiffs, Set<String> defendants) {
        if (!StringUtils.hasText(summary)) {
            return;
        }
        Matcher agent = AGENT_PLAINTIFF.matcher(summary);
        if (agent.find()) {
            plaintiffs.add(agent.group(1).trim());
        }
        Matcher counter = COUNTERPARTY.matcher(summary);
        if (counter.find()) {
            defendants.add(counter.group(1).trim());
        }
        Matcher partyA = PARTY_A.matcher(summary);
        if (partyA.find()) {
            defendants.add(partyA.group(1).trim());
        }
        Matcher partyB = PARTY_B.matcher(summary);
        if (partyB.find()) {
            plaintiffs.add(partyB.group(1).trim());
        }
    }

    private static void inferFromFactPacks(List<String> packs, Set<String> plaintiffs, Set<String> defendants) {
        if (packs == null) {
            return;
        }
        for (String pack : packs) {
            if (!StringUtils.hasText(pack)) {
                continue;
            }
            try {
                JsonNode root = MAPPER.readTree(pack);
                JsonNode facts = root.path("facts");
                if (!facts.isArray()) {
                    continue;
                }
                for (JsonNode fact : facts) {
                    String type = fact.path("type").asText("").toUpperCase();
                    String quote = fact.path("quote").asText("");
                    if (!StringUtils.hasText(quote)) {
                        continue;
                    }
                    if ("PARTY".equals(type) || quote.contains("甲方") || quote.contains("乙方")) {
                        applyPartyQuote(quote, plaintiffs, defendants);
                    }
                }
            } catch (Exception ignored) {
                // skip malformed pack
            }
        }
    }

    private static void applyPartyQuote(String quote, Set<String> plaintiffs, Set<String> defendants) {
        Matcher partyA = PARTY_A.matcher(quote);
        if (partyA.find()) {
            defendants.add(partyA.group(1).trim());
        }
        Matcher partyB = PARTY_B.matcher(quote);
        if (partyB.find()) {
            plaintiffs.add(partyB.group(1).trim());
        }
    }

    private static List<String> cleanParties(List<String> raw) {
        return OrganizePartyClaimSanitizer.cleanParties(raw, false);
    }
}
