package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class AcceptanceEvidenceExtractor implements ContractEvidenceExtractor {

    static final List<Pattern> RISK_KEYWORDS = List.of(
            Pattern.compile("资料缺失"),
            Pattern.compile("培训未进行"),
            Pattern.compile("进一步优化"),
            Pattern.compile("整改"));

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public boolean supports(Set<ContractCapability> capabilities) {
        return capabilities.contains(ContractCapability.DELIVERY_OR_ACCEPTANCE)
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
            String materialName = materialName(sync, i);
            if (!StringUtils.hasText(pack)) {
                continue;
            }
            try {
                JsonNode root = MAPPER.readTree(pack);
                JsonNode facts = root.path("facts");
                if (!facts.isArray()) {
                    continue;
                }
                String packText = buildPackText(facts);
                boolean acceptanceContext = isAcceptanceContext(materialName, packText);
                LinkedHashSet<String> rectificationItems = new LinkedHashSet<>();
                int riskPage = 0;
                String riskFactId = "";

                for (JsonNode fact : facts) {
                    String searchable = searchableText(fact);
                    String quote = P03FactTextPolicy.stripAttachmentChrome(fact.path("quote").asText(""));
                    boolean declaredRisk = "RECTIFICATION_RISK".equals(
                            fact.path("payload").path("kind").asText(""));
                    boolean risk = declaredRisk || isRiskAtom(searchable);
                    if (declaredRisk) {
                        collectDeclaredRiskItems(fact, rectificationItems);
                        if (riskPage == 0) {
                            riskPage = pageOf(fact);
                            riskFactId = fact.path("factId").asText("");
                        }
                        continue;
                    }
                    if (acceptanceContext && risk) {
                        String item = extractRectificationItem(fact, quote, searchable);
                        if (StringUtils.hasText(item)) {
                            rectificationItems.add(item);
                            if (riskPage == 0) {
                                riskPage = pageOf(fact);
                                riskFactId = fact.path("factId").asText("");
                            }
                        }
                    }
                }

                if (!rectificationItems.isEmpty()) {
                    out.add(rectificationRiskFact(
                            materialName, riskFactId, riskPage, rectificationItems, packText));
                }

                for (JsonNode fact : facts) {
                    String type = fact.path("type").asText("").toUpperCase();
                    String searchable = searchableText(fact);
                    String quote = P03FactTextPolicy.stripAttachmentChrome(fact.path("quote").asText(""));
                    boolean declaredRisk = "RECTIFICATION_RISK".equals(
                            fact.path("payload").path("kind").asText(""));
                    if (declaredRisk || (acceptanceContext && isRiskAtom(searchable))) {
                        continue;
                    }
                    boolean acceptanceFact = "ACCEPTANCE".equals(type)
                            || containsAny(searchable, "验收", "交付", "签收", "初验", "终验");
                    if (acceptanceContext && acceptanceFact && P03FactTextPolicy.isMeaningfulEvidence(quote)) {
                        EvidenceFact cautious = cautiousAcceptanceFact(
                                fact, quote, materialName, searchable, !rectificationItems.isEmpty());
                        if (cautious != null) {
                            out.add(cautious);
                        }
                    }
                }
            } catch (Exception ignored) {
                // skip
            }
        }
        return out;
    }

    static String searchableText(JsonNode fact) {
        return String.join(" ",
                fact.path("type").asText(""),
                fact.path("quote").asText(""),
                fact.path("payload").isMissingNode() ? "" : fact.path("payload").toString());
    }

    static boolean isAcceptanceContext(String materialName, String packText) {
        return (materialName != null && materialName.contains("验收"))
                || containsAny(packText, "验收", "交付", "整改");
    }

    static boolean isRiskAtom(String searchable) {
        return containsAny(searchable, RISK_KEYWORDS)
                || containsAny(searchable, "未完成", "不合格", "缺陷", "待整改", "维修");
    }

    static boolean isRectificationRisk(String searchable, String materialName, String packText) {
        return isAcceptanceContext(materialName, packText) && isRiskAtom(searchable);
    }

    private static String buildPackText(JsonNode facts) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode fact : facts) {
            sb.append(searchableText(fact)).append(' ');
        }
        return sb.toString();
    }

    private static void collectDeclaredRiskItems(JsonNode fact, LinkedHashSet<String> rectificationItems) {
        JsonNode items = fact.path("payload").path("items");
        if (items.isArray() && !items.isEmpty()) {
            for (JsonNode item : items) {
                String normalized = normalizeRectificationItem(item.asText(""));
                if (StringUtils.hasText(normalized)) {
                    rectificationItems.add(normalized);
                }
            }
            return;
        }
        String quote = P03FactTextPolicy.stripAttachmentChrome(fact.path("quote").asText(""));
        String searchable = searchableText(fact);
        String fallback = extractRectificationItem(fact, quote, searchable);
        if (StringUtils.hasText(fallback)) {
            rectificationItems.add(fallback);
        }
    }

    private static String extractRectificationItem(JsonNode fact, String quote, String searchable) {
        if (P03FactTextPolicy.isMeaningfulEvidence(quote)) {
            return quote;
        }
        JsonNode payload = fact.path("payload");
        if (!payload.isMissingNode()) {
            String payloadText = payload.path("text").asText("");
            if (StringUtils.hasText(payloadText)) {
                return payloadText;
            }
            String clean = P03FactTextPolicy.stripAttachmentChrome(payload.toString());
            if (P03FactTextPolicy.hasBusinessSignal(clean)) {
                return clean;
            }
        }
        for (Pattern p : RISK_KEYWORDS) {
            if (p.matcher(searchable).find()) {
                return p.pattern();
            }
        }
        return "";
    }

    private static EvidenceFact rectificationRiskFact(
            String materialName,
            String factId,
            int page,
            LinkedHashSet<String> items,
            String packText) {
        String joined = String.join("；", items);
        String relation = materialRelation(materialName, packText);
        String text = "验收存在整改/关联待核：" + truncate(joined) + "。"
                + "该材料仅反映" + relation + "，不能单独证明本合同终验合格；"
                + "需核对与本合同的关联、整改完成情况及终验材料。";
        return new EvidenceFact("ACCEPTANCE", text, materialName, factId, page, "RISK").truncated();
    }

    private static String materialRelation(String materialName, String packText) {
        String combined = (materialName == null ? "" : materialName) + packText;
        if (containsAny(combined, "总包方", "施工单位", "项目验收", "总包")) {
            return "关联项目/总包验收";
        }
        return "验收材料";
    }

    private static EvidenceFact cautiousAcceptanceFact(
            JsonNode fact, String quote, String materialName, String searchable, boolean materialHasRisk) {
        if (isTitleOnly(quote)) {
            return null;
        }
        if (P03FactTextPolicy.isWeakAcceptanceLabel(quote)) {
            return null;
        }
        String text;
        if (containsAny(searchable, "终验合格", "竣工验收合格")) {
            text = quote + "（是否对应本合同终验须核对材料关联）";
        } else if (containsAny(searchable, "到货", "签收", "初验")) {
            text = quote + "（仅能证明到货/初验，不能单独证明终验）";
        } else if (quote.contains("验收表") && quote.length() < 20) {
            return null;
        } else if (materialHasRisk) {
            text = quote + "（不能单独证明终验）";
        } else {
            text = quote;
        }
        return new EvidenceFact(
                "ACCEPTANCE",
                truncate(text),
                materialName,
                fact.path("factId").asText(""),
                pageOf(fact),
                "CONFIRMED").truncated();
    }

    private static boolean isTitleOnly(String quote) {
        if (!StringUtils.hasText(quote)) {
            return true;
        }
        return quote.contains("验收表") && !P03FactTextPolicy.hasBusinessSignal(quote.replace("验收表", ""));
    }

    static boolean containsAny(String text, String... terms) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String term : terms) {
            if (text.contains(term)) {
                return true;
            }
        }
        return false;
    }

    static boolean containsAny(String text, List<Pattern> patterns) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (Pattern p : patterns) {
            if (p.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<PendingCheck> pendingChecks(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        List<PendingCheck> out = new ArrayList<>();
        boolean hasAcceptanceMaterial = facts.stream().anyMatch(f -> "ACCEPTANCE".equals(f.type()));
        if (!hasAcceptanceMaterial) {
            return out;
        }
        boolean hasRisk = facts.stream()
                .anyMatch(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()));
        if (hasRisk) {
            out.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION,
                    "QUALITY",
                    "待核：验收材料记载整改事项，需补整改完成、复验及本合同终验材料",
                    "影响验收材料与本合同的关联及终验认定",
                    "AcceptanceEvidenceExtractor"));
            out.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                    "ACCEPTANCE",
                    "待补本合同终验报告，以及验收材料与本合同的关联证明",
                    "影响终验及质保期相关付款条件是否成就",
                    "AcceptanceEvidenceExtractor"));
            out.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.RECTIFICATION_AND_QUALITY,
                    "QUALITY",
                    "待补整改完成、质量异议及质保期起算/届满材料",
                    "影响验收结论及质保责任认定",
                    "AcceptanceEvidenceExtractor"));
            return out;
        }
        if (EvidenceCoverageAssessor.assessFinalAcceptanceAndWarranty(sync, facts)
                != EvidenceSufficiency.PRESENT) {
            out.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                    "ACCEPTANCE",
                    "待补本合同终验报告，以及验收材料与本合同的关联证明",
                    "影响终验及质保期相关付款条件是否成就",
                    "AcceptanceEvidenceExtractor"));
        }
        return out;
    }

    static String normalizeRectificationItem(String item) {
        if (!StringUtils.hasText(item)) {
            return "";
        }
        String cleaned = item.trim()
                .replaceAll("【附件：[^】]+】", "")
                .replaceAll("^[\\s\\d、.()（）①②③④⑤⑥⑦⑧⑨⑩]+", "")
                .replaceAll("\\s+[1-9]\\d{0,1}\\s*[、．.]\\s*$", "")
                .replaceAll("[；;。]+$", "")
                .trim();
        if (!P03FactTextPolicy.isMeaningfulEvidence(cleaned) && cleaned.length() < 4) {
            return "";
        }
        return cleaned;
    }

    static int pageOf(JsonNode fact) {
        int page = fact.path("pageFrom").asInt(0);
        return page > 0 ? page : fact.path("pageNo").asInt(0);
    }

    static String materialName(CaseSyncSnapshot sync, int index) {
        if (sync.getAttachmentFactPackNames() != null
                && index < sync.getAttachmentFactPackNames().size()
                && StringUtils.hasText(sync.getAttachmentFactPackNames().get(index))) {
            return sync.getAttachmentFactPackNames().get(index);
        }
        if (sync.getAttachmentDigest() != null && index < sync.getAttachmentDigest().size()) {
            return PaymentPhaseLedger.sourceOf(sync.getAttachmentDigest().get(index));
        }
        return "合同附件";
    }

    static String truncate(String text) {
        if (text == null || text.length() <= 300) {
            return text == null ? "" : text;
        }
        return text.substring(0, 140) + " … " + text.substring(text.length() - 140);
    }
}
