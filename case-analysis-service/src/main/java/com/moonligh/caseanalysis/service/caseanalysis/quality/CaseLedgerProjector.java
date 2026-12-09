package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 将既有 P03 输出投影为可消费账本；不擅自把用户主张升级为已证实。 */
@Component
public class CaseLedgerProjector {
    private static final Pattern MONEY = Pattern.compile("(?:人民币|RMB|￥|¥)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:元|万元|万)?");
    private static final Pattern USCC = Pattern.compile("(?i)(?<![0-9A-Z])[0-9A-HJ-NPQRTUWXY]{18}(?![0-9A-Z])");
    private static final Pattern DATE = Pattern.compile("(20\\d{2}[-年/.]\\d{1,2}([-月/.]\\d{1,2})?日?)");
    private static final Pattern CLAUSE = Pattern.compile("(?:第?[一二三四五六七八九十\\d]+条|[0-9]+\\.[0-9]+)");
    private static final ObjectMapper JSON = new ObjectMapper();

    public void refresh(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getOrganize() == null) return;
        CaseOrganizeSnapshot org = doc.getOrganize();
        Map<String, FactItem> priorById = indexFacts(doc.getFactLedger());
        Map<String, PartyResolution> priorParties = indexParties(doc.getPartyResolutions());
        doc.setFactLedger(facts(org, priorById));
        doc.setClaimLedger(claims(org, doc.getSync()));
        doc.setPartyResolutions(parties(org, doc.getSync(), priorParties));
    }

    private static List<FactItem> facts(CaseOrganizeSnapshot org, Map<String, FactItem> priorById) {
        Map<String, FactItem> byConflictKey = new LinkedHashMap<>();
        Map<String, FactItem> byExactKey = new LinkedHashMap<>();
        int index = 0;
        for (String text : org.getFacts() == null ? List.<String>of() : org.getFacts()) {
            if (!StringUtils.hasText(text)) continue;
            FactItem item = new FactItem();
            item.setFactId("fact-ledger-" + (++index));
            item.setStatement(text.trim());
            item.setSubject(extractSubject(text));
            item.setPredicate(extractPredicate(text));
            item.setObjectValue(extractObject(text));
            item.setValue(item.getObjectValue());
            item.setDate(extractDate(text));
            item.setContractClause(extractClause(text));
            item.setNormalizedKey(exactKey(item));
            item.setStatus(text.contains("[用户陈述]") ? "USER_ASSERTED" : "PENDING_VERIFY");
            FactItem prior = findPriorFact(priorById, item);
            if (prior != null && StringUtils.hasText(prior.getResolution())) {
                item.setResolution(prior.getResolution());
                item.setResolutionNote(prior.getResolutionNote());
                item.setResolvedBy(prior.getResolvedBy());
                item.setResolvedAt(prior.getResolvedAt());
                item.setStatus(prior.getStatus());
                item.setEvidenceIds(new ArrayList<>(prior.getEvidenceIds() == null ? List.of() : prior.getEvidenceIds()));
            }
            String conflictKey = conflictKey(item);
            FactItem existingConflict = byConflictKey.get(conflictKey);
            if (existingConflict != null && !sameValue(existingConflict, item)) {
                // 同一 subject+predicate+date+clause 但金额/日期/状态/相对方不同 → 双向冲突，保留两个 FactItem。
                linkConflict(existingConflict, item);
                byExactKey.put(item.getNormalizedKey() + "#" + item.getFactId(), item);
                continue;
            }
            FactItem same = byExactKey.get(item.getNormalizedKey());
            if (same != null) {
                // 同键合并来源，不丢事实 ID：保留先出现的，把后出现 ID 记入 evidenceIds 溯源槽。
                if (!same.getEvidenceIds().contains(item.getFactId())) {
                    same.getEvidenceIds().add(item.getFactId());
                }
                continue;
            }
            byExactKey.put(item.getNormalizedKey(), item);
            byConflictKey.putIfAbsent(conflictKey, item);
        }
        List<FactItem> out = new ArrayList<>(byExactKey.values());
        return out;
    }

    private static void linkConflict(FactItem a, FactItem b) {
        if (!a.getConflictsWith().contains(b.getFactId())) a.getConflictsWith().add(b.getFactId());
        if (!b.getConflictsWith().contains(a.getFactId())) b.getConflictsWith().add(a.getFactId());
        if (!"VERIFIED".equals(a.getStatus()) && !"REJECTED".equals(a.getStatus())) a.setStatus("UNRESOLVED");
        if (!"VERIFIED".equals(b.getStatus()) && !"REJECTED".equals(b.getStatus())) b.setStatus("UNRESOLVED");
    }

    private static boolean sameValue(FactItem a, FactItem b) {
        return normalize(a.getObjectValue()).equals(normalize(b.getObjectValue()))
                && normalize(a.getValue()).equals(normalize(b.getValue()));
    }

    private static String exactKey(FactItem item) {
        return String.join("|",
                normalize(item.getSubject()),
                normalize(item.getPredicate()),
                normalize(item.getObjectValue()),
                normalize(item.getDate()),
                normalize(item.getContractClause()));
    }

    private static String conflictKey(FactItem item) {
        return String.join("|",
                normalize(item.getSubject()),
                normalize(item.getPredicate()),
                normalize(item.getDate()),
                normalize(item.getContractClause()));
    }

    private static List<ClaimItem> claims(CaseOrganizeSnapshot org, CaseSyncSnapshot sync) {
        List<ClaimItem> out = new ArrayList<>();
        int index = 0;
        for (String claim : org.getClaims() == null ? List.<String>of() : org.getClaims()) {
            if (!StringUtils.hasText(claim)) continue;
            ClaimItem item = new ClaimItem();
            item.setClaimId("claim-" + (++index));
            item.setType(claim.contains("诉讼费用") ? "COST" : claim.contains("违约金") ? "LIQUIDATED_DAMAGES" : claim.contains("利息") ? "INTEREST" : "PRINCIPAL");
            item.setCalculation(claim.trim());
            BigDecimal claimed = extractAmount(claim);
            item.setAssertedAmount(claimed);
            item.setClaimedAmount(claimed);
            item.setProvenDueAmount(null);
            item.setProvenAmount(null);
            item.setStatus("USER_ASSERTED");
            item.getMissingEvidence().add("支持" + typeLabel(item.getType()) + "金额及计算依据的合同、结算、付款或对账材料");
            bindProvenAmount(item, sync);
            item.syncAmountAliases();
            out.add(item);
        }
        return out;
    }

    private static List<PartyResolution> parties(
            CaseOrganizeSnapshot org, CaseSyncSnapshot sync, Map<String, PartyResolution> prior) {
        List<PartyResolution> out = new ArrayList<>();
        addParties(out, org.getPlaintiffs(), "PLAINTIFF", prior);
        addParties(out, org.getDefendants(), "DEFENDANT", prior);
        addParties(out, org.getThirdParties(), "THIRD_PARTY", prior);
        out.forEach(party -> {
            if (!"PROVEN".equals(party.getStatus()) && !"REJECTED".equals(party.getStatus())) {
                bindPartyEvidence(party, sync);
            }
        });
        return out;
    }

    private static void addParties(
            List<PartyResolution> out, List<String> names, String role, Map<String, PartyResolution> prior) {
        if (names == null) return;
        for (String name : names) if (StringUtils.hasText(name)) {
            String partyId = role.toLowerCase(Locale.ROOT) + "-" + (out.size() + 1);
            PartyResolution preserved = prior.get(partyId);
            if (preserved == null) {
                preserved = prior.values().stream()
                        .filter(p -> p != null && name.trim().equals(p.getCanonicalName()))
                        .findFirst().orElse(null);
            }
            PartyResolution party = new PartyResolution();
            party.setPartyId(partyId);
            party.setCanonicalName(name.trim());
            party.setRole(role);
            party.setRelation("UNKNOWN");
            party.setStatus("PENDING_VERIFY");
            party.setAliases(new ArrayList<>(List.of(name.trim())));
            Matcher code = USCC.matcher(name);
            if (code.find()) party.setUnifiedSocialCreditCode(code.group());
            if (preserved != null && ("PROVEN".equals(preserved.getStatus()) || "REJECTED".equals(preserved.getStatus())
                    || StringUtils.hasText(preserved.getConfirmationNote()))) {
                party.setStatus(preserved.getStatus());
                party.setRelation(preserved.getRelation());
                party.setAliases(preserved.getAliases() == null ? party.getAliases() : new ArrayList<>(preserved.getAliases()));
                party.setUnifiedSocialCreditCode(StringUtils.hasText(preserved.getUnifiedSocialCreditCode())
                        ? preserved.getUnifiedSocialCreditCode() : party.getUnifiedSocialCreditCode());
                party.setEvidenceIds(new ArrayList<>(preserved.getEvidenceIds() == null ? List.of() : preserved.getEvidenceIds()));
                party.setRelationshipEvidenceIds(new ArrayList<>(
                        preserved.getRelationshipEvidenceIds() == null ? List.of() : preserved.getRelationshipEvidenceIds()));
                party.setRelationshipTypes(new ArrayList<>(
                        preserved.getRelationshipTypes() == null ? List.of() : preserved.getRelationshipTypes()));
                party.setConfirmedBy(preserved.getConfirmedBy());
                party.setConfirmedAt(preserved.getConfirmedAt());
                party.setConfirmationNote(preserved.getConfirmationNote());
            }
            out.add(party);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").replaceAll("\\[[^]]*]", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String extractSubject(String text) {
        String clean = text.replaceAll("\\[[^]]*]", "").trim();
        int cut = indexOfAny(clean, "与", "向", "对", "应", "已", "未", "于");
        if (cut > 1 && cut < 40) return clean.substring(0, cut).trim();
        return clean.length() > 20 ? clean.substring(0, 20) : clean;
    }

    private static String extractPredicate(String text) {
        if (text.contains("支付") || text.contains("付款")) return "PAYMENT";
        if (text.contains("验收")) return "ACCEPTANCE";
        if (text.contains("交付") || text.contains("供货")) return "DELIVERY";
        if (text.contains("签订") || text.contains("合同")) return "CONTRACT";
        if (text.contains("欠款") || text.contains("尚欠")) return "ARREARS";
        return "STATEMENT";
    }

    private static String extractObject(String text) {
        BigDecimal amount = extractAmount(text);
        if (amount != null) return amount.toPlainString();
        String clean = text.replaceAll("\\[[^]]*]", "").trim();
        return clean.length() > 80 ? clean.substring(0, 80) : clean;
    }

    private static String extractDate(String text) {
        Matcher m = DATE.matcher(text == null ? "" : text);
        return m.find() ? m.group() : "";
    }

    private static String extractClause(String text) {
        Matcher m = CLAUSE.matcher(text == null ? "" : text);
        return m.find() ? m.group() : "";
    }

    private static int indexOfAny(String text, String... tokens) {
        int best = -1;
        for (String token : tokens) {
            int i = text.indexOf(token);
            if (i >= 0 && (best < 0 || i < best)) best = i;
        }
        return best;
    }

    private static BigDecimal extractAmount(String text) {
        Matcher matcher = MONEY.matcher(text == null ? "" : text);
        if (!matcher.find()) return null;
        try {
            BigDecimal amount = new BigDecimal(matcher.group(1).replace(",", ""));
            String matched = matcher.group();
            BigDecimal normalized = matched.contains("万元") ? amount.multiply(BigDecimal.valueOf(10_000)) : amount;
            return new BigDecimal(normalized.stripTrailingZeros().toPlainString());
        } catch (NumberFormatException ignored) { return null; }
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case "INTEREST" -> "利息";
            case "LIQUIDATED_DAMAGES" -> "违约金";
            case "COST" -> "诉讼费用";
            default -> "本金";
        };
    }

    private static void bindProvenAmount(ClaimItem item, CaseSyncSnapshot sync) {
        if (item.getAssertedAmount() == null || sync == null || sync.getAttachmentFactPacks() == null) return;
        forEachFact(sync, (fact, attachmentId) -> {
            String type = fact.path("type").asText("").toUpperCase(Locale.ROOT);
            if (!(type.contains("amount") || type.contains("ARREARS") || type.contains("SETTLEMENT") || type.contains("RECEIVABLE"))) return;
            String quote = fact.path("quote").asText("") + " " + fact.path("payload").toString();
            BigDecimal amount = extractAmount(quote);
            if (amount != null && amount.compareTo(item.getAssertedAmount()) == 0) {
                item.setProvenDueAmount(amount);
                item.setProvenAmount(amount);
                item.setStatus("VERIFIED");
                item.getEvidenceIds().add(fact.path("factId").asText(attachmentId));
                item.getMissingEvidence().clear();
            }
        });
    }

    private static void bindPartyEvidence(PartyResolution party, CaseSyncSnapshot sync) {
        if (sync == null || sync.getAttachmentFactPacks() == null) return;
        forEachFact(sync, (fact, attachmentId) -> {
            String quote = fact.path("quote").asText("") + " " + fact.path("payload").toString();
            if (!quote.contains(party.getCanonicalName())) return;
            String factId = fact.path("factId").asText(attachmentId);
            if (!party.getEvidenceIds().contains(factId)) party.getEvidenceIds().add(factId);
            Matcher code = USCC.matcher(quote);
            if (code.find()) party.setUnifiedSocialCreditCode(code.group());
            String type = fact.path("type").asText("").toUpperCase(Locale.ROOT);
            if (type.contains("CONTRACT")) {
                party.getRelationshipTypes().add("CONTRACT");
                party.setRelation("CONTRACT_PARTY");
            }
            if (type.contains("PROJECT")) {
                party.getRelationshipTypes().add("PROJECT");
                if ("UNKNOWN".equals(party.getRelation())) party.setRelation("PROJECT_PARTY");
            }
            if (!party.getRelationshipEvidenceIds().contains(factId)) party.getRelationshipEvidenceIds().add(factId);
            // 自动命中仅提升为待核线索的材料回链；人工确认前不得静默升为 PROVEN。
            if (!"PROVEN".equals(party.getStatus()) && !"REJECTED".equals(party.getStatus())) {
                party.setStatus("PENDING_VERIFY");
            }
        });
        party.setRelationshipTypes(new ArrayList<>(new java.util.LinkedHashSet<>(party.getRelationshipTypes())));
    }

    private static FactItem findPriorFact(Map<String, FactItem> priorById, FactItem item) {
        FactItem byId = priorById.get(item.getFactId());
        if (byId != null) return byId;
        for (FactItem prior : priorById.values()) {
            if (prior != null && item.getNormalizedKey().equals(prior.getNormalizedKey())) return prior;
            if (prior != null && normalize(item.getStatement()).equals(normalize(prior.getStatement()))) return prior;
        }
        return null;
    }

    private static Map<String, FactItem> indexFacts(List<FactItem> facts) {
        Map<String, FactItem> map = new LinkedHashMap<>();
        if (facts == null) return map;
        for (FactItem fact : facts) if (fact != null && StringUtils.hasText(fact.getFactId())) map.put(fact.getFactId(), fact);
        return map;
    }

    private static Map<String, PartyResolution> indexParties(List<PartyResolution> parties) {
        Map<String, PartyResolution> map = new LinkedHashMap<>();
        if (parties == null) return map;
        for (PartyResolution party : parties) if (party != null && StringUtils.hasText(party.getPartyId())) {
            map.put(party.getPartyId(), party);
        }
        return map;
    }

    private static void forEachFact(CaseSyncSnapshot sync, FactConsumer consumer) {
        for (String pack : sync.getAttachmentFactPacks()) try {
            JsonNode root = JSON.readTree(pack);
            String attachmentId = root.path("attachmentId").asText("");
            for (JsonNode fact : root.path("facts")) consumer.accept(fact, attachmentId);
        } catch (Exception ignored) {
            // 非法历史材料卡不能被当作已证实证据。
        }
    }

    @FunctionalInterface
    private interface FactConsumer { void accept(JsonNode fact, String attachmentId); }
}
