package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PaymentConditionItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 由确认稿 PAYMENT 原子事实构建的付款期次账本；条款号是主键，相同比例必须保留多期。
 */
public final class PaymentPhaseLedger {

    static final Pattern RATIO = Pattern.compile("(?<![0-9])([0-9]{1,3}(?:\\.[0-9]+)?\\s*%|[0-9]{1,3}(?:\\.[0-9]+)?\\s*％)");
    static final Pattern AMOUNT = Pattern.compile("[¥￥]?\\s*[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?\\s*元|[0-9]{4,7}(?:\\.[0-9]+)?\\s*元");
    private static final Pattern CLAUSE_BAR = Pattern.compile("(?<![0-9])([0-9]+\\.[0-9]+)\\s*条");
    private static final Pattern CLAUSE_START = Pattern.compile("^\\s*([0-9]+\\.[0-9]+)(?=\\s|\\.|…|…)");
    private static final Pattern ORDINAL = Pattern.compile("第\\s*([一二三四五六七八九十0-9]+)\\s*期");
    private static final Pattern JSON_PHASE = Pattern.compile("\\\"phase\\\"\\s*:\\s*\\\"([0-9]+\\.[0-9]+)\\\"");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<ContractPaymentPhase> phases;

    private PaymentPhaseLedger(List<ContractPaymentPhase> phases) {
        this.phases = phases;
    }

    public static PaymentPhaseLedger from(CaseSyncSnapshot sync) {
        List<ContractPaymentPhase> out = new ArrayList<>();
        if (sync == null) {
            return new PaymentPhaseLedger(out);
        }
        if (sync.getAttachmentFactPacks() != null) {
            for (int i = 0; i < sync.getAttachmentFactPacks().size(); i++) {
                String pack = sync.getAttachmentFactPacks().get(i);
                String fileName = fileNameOf(sync, i);
                extractFromFactPack(pack, fileName, out);
            }
        }
        if (out.isEmpty() && sync.getAttachmentDigest() != null) {
            for (String digest : sync.getAttachmentDigest()) {
                if (StringUtils.hasText(digest)) {
                    extractByClause(digest, out);
                }
            }
        }
        return new PaymentPhaseLedger(dedupeByClause(out));
    }

    /** 从 P03 分片入参提取本片可见的事实包，避免拿全案账本卡死单期分片。 */
    public static PaymentPhaseLedger fromP03Payload(String payload, CaseSyncSnapshot fallback) {
        CaseSyncSnapshot shard = shardSync(payload, fallback);
        return from(shard == null ? fallback : shard);
    }

    public List<ContractPaymentPhase> phases() {
        return phases;
    }

    public boolean isEmpty() {
        return phases == null || phases.isEmpty();
    }

    public int size() {
        return isEmpty() ? 0 : phases.size();
    }

    /** 合同条款号：3.1条、句首 3.1 ...、第N期。金额小数不得当作期次。 */
    public static String clauseNo(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        Matcher bar = CLAUSE_BAR.matcher(text);
        if (bar.find()) {
            return bar.group(1);
        }
        Matcher json = JSON_PHASE.matcher(text);
        if (json.find()) {
            return json.group(1);
        }
        Matcher start = CLAUSE_START.matcher(text);
        if (start.find() && looksLikePhaseContext(text)) {
            return start.group(1);
        }
        Matcher ordinal = ORDINAL.matcher(text);
        if (ordinal.find()) {
            return "第" + ordinal.group(1) + "期";
        }
        return "";
    }

    static String lastRatio(String context) {
        if (!StringUtils.hasText(context)) {
            return null;
        }
        Matcher matcher = RATIO.matcher(context);
        String last = null;
        while (matcher.find()) {
            last = matcher.group(1).replaceAll("\\s+", "");
        }
        return last;
    }

    static String findAmount(String context) {
        if (!StringUtils.hasText(context)) {
            return null;
        }
        Matcher matcher = AMOUNT.matcher(context);
        return matcher.find() ? matcher.group().replaceAll("\\s+", "") : null;
    }

    static String findDueRule(String context) {
        if (!StringUtils.hasText(context)) {
            return null;
        }
        Matcher matcher = Pattern.compile("[^。；]{0,35}(?:\\d+\\s*(?:个)?工作日|\\d+\\s*日)[^。；]{0,20}").matcher(context);
        return matcher.find() ? matcher.group().trim() : null;
    }

    public static boolean isIncomplete(ContractPaymentPhase phase) {
        if (phase == null || !StringUtils.hasText(phase.getPhase())) {
            return true;
        }
        boolean money = StringUtils.hasText(phase.getRatio()) || StringUtils.hasText(phase.getAmount());
        boolean cond = StringUtils.hasText(phase.getConditions());
        boolean source = StringUtils.hasText(phase.getSource())
                || (phase.getEvidenceFactIds() != null && !phase.getEvidenceFactIds().isEmpty())
                || (phase.getEvidencePages() != null && !phase.getEvidencePages().isEmpty());
        boolean conditionStatus = StringUtils.hasText(phase.getConditionStatus());
        boolean dispute = StringUtils.hasText(phase.getDispute());
        return !money || !cond || !conditionStatus || !source || !dispute;
    }

    /** 材料账本中的每一期都必须在 P03 计划中以相同期次完整出现。 */
    public static boolean hasIncompletePlan(CaseSyncSnapshot sync, com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot organize) {
        PaymentPhaseLedger expected = from(sync);
        if (expected.isEmpty()) {
            return false;
        }
        if (organize == null || organize.getPaymentPhases() == null) {
            return true;
        }
        Map<String, ContractPaymentPhase> actual = new LinkedHashMap<>();
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase != null && StringUtils.hasText(phase.getPhase())) {
                actual.put(canonicalClause(phase.getPhase()), phase);
            }
        }
        for (ContractPaymentPhase phase : expected.phases()) {
            ContractPaymentPhase matched = actual.get(canonicalClause(phase.getPhase()));
            if (matched == null || isIncomplete(matched)) {
                return true;
            }
        }
        return false;
    }

    static void fillBlank(ContractPaymentPhase target, ContractPaymentPhase source) {
        if (target == null || source == null) {
            return;
        }
        if (!StringUtils.hasText(target.getRatio())) {
            target.setRatio(source.getRatio());
        }
        if (!StringUtils.hasText(target.getAmount())) {
            target.setAmount(source.getAmount());
        }
        if (!StringUtils.hasText(target.getConditions())) {
            target.setConditions(source.getConditions());
        }
        if (!StringUtils.hasText(target.getDueRule())) {
            target.setDueRule(source.getDueRule());
        }
        if (!StringUtils.hasText(target.getSource())) {
            target.setSource(source.getSource());
        }
        if (!StringUtils.hasText(target.getStatus())) {
            target.setStatus(source.getStatus());
        }
        if (!StringUtils.hasText(target.getConditionStatus())) {
            target.setConditionStatus(source.getConditionStatus());
        }
        if (!StringUtils.hasText(target.getClaimStatus())) {
            target.setClaimStatus(source.getClaimStatus());
        }
        if (!StringUtils.hasText(target.getDispute())) {
            target.setDispute(source.getDispute());
        }
        if ((target.getConditionItems() == null || target.getConditionItems().isEmpty())
                && source.getConditionItems() != null) {
            target.setConditionItems(new ArrayList<>(source.getConditionItems()));
        }
        mergeIds(target.getEvidenceFactIds(), source.getEvidenceFactIds());
        mergeIds(target.getEvidencePages(), source.getEvidencePages());
    }

    private static void extractFromFactPack(String raw, String fileName, List<ContractPaymentPhase> out) {
        if (!StringUtils.hasText(raw)) {
            return;
        }
        try {
            JsonNode root = MAPPER.readTree(raw);
            JsonNode facts = root.path("facts");
            if (facts.isArray() && facts.size() > 0) {
                for (JsonNode fact : facts) {
                    if (!"PAYMENT".equalsIgnoreCase(fact.path("type").asText())) {
                        continue;
                    }
                    JsonNode term = fact.path("payload");
                    String quote = fact.path("quote").asText("");
                    String phaseNo = term.path("phase").asText("").trim();
                    if (!StringUtils.hasText(phaseNo)) {
                        phaseNo = clauseNo(quote);
                    }
                    if (!StringUtils.hasText(phaseNo)) {
                        continue;
                    }
                    String text = firstText(term.path("conditions").asText(""), term.path("text").asText(""), quote);
                    ContractPaymentPhase phase = new ContractPaymentPhase();
                    phase.setPhase(canonicalClause(phaseNo));
                    phase.setConditions(text);
                    phase.setRatio(lastRatio(text));
                    phase.setAmount(findAmount(text));
                    phase.setDueRule(findDueRule(text));
                    int pageFrom = fact.path("pageFrom").asInt(0);
                    int pageTo = fact.path("pageTo").asInt(pageFrom);
                    String label = StringUtils.hasText(fileName) ? fileName : "合同附件";
                    phase.setSource(formatPageRange(label, pageFrom, pageTo));
                    String factId = fact.path("factId").asText("");
                    if (StringUtils.hasText(factId)) {
                        phase.getEvidenceFactIds().add(factId);
                    }
                    if (pageFrom > 0) {
                        phase.getEvidencePages().add(formatPageRange(label, pageFrom, pageTo));
                    }
                    phase.setConditionStatus("UNPROVEN");
                    phase.setClaimStatus("NOT_CONFIRMED");
                    phase.setDispute(firstText(term.path("dispute").asText(""), "TO_VERIFY"));
                    phase.setStatus("CONFIRMED");
                    fillConditionItems(phase);
                    out.add(phase);
                }
                return;
            }
            JsonNode terms = root.path("transaction").path("paymentTerms");
            if (!terms.isArray()) {
                return;
            }
            for (JsonNode term : terms) {
                String phaseNo = term.path("phase").asText("").trim();
                if (!StringUtils.hasText(phaseNo)) {
                    continue;
                }
                ContractPaymentPhase phase = new ContractPaymentPhase();
                phase.setPhase(canonicalClause(phaseNo));
                String text = firstText(term.path("conditions").asText(""), term.path("text").asText(""), term.path("quote").asText(""));
                phase.setConditions(text);
                phase.setRatio(lastRatio(text));
                phase.setAmount(findAmount(text));
                phase.setDueRule(findDueRule(text));
                phase.setSource(term.path("sourcePages").isArray() && !term.path("sourcePages").isEmpty()
                        ? (StringUtils.hasText(fileName) ? fileName : "合同附件") + ":p." + term.path("sourcePages").get(0).asText()
                        : (StringUtils.hasText(fileName) ? fileName : "合同附件"));
                phase.setStatus("CONFIRMED");
                phase.setConditionStatus("UNPROVEN");
                phase.setClaimStatus("NOT_CONFIRMED");
                phase.setDispute(firstText(term.path("dispute").asText(""), "TO_VERIFY"));
                fillConditionItems(phase);
                out.add(phase);
            }
        } catch (Exception ignored) {
            // 非 JSON 事实包回退 digest。
        }
    }

    private static void extractByClause(String digest, List<ContractPaymentPhase> out) {
        Matcher bar = CLAUSE_BAR.matcher(digest);
        List<int[]> hits = new ArrayList<>();
        List<String> nos = new ArrayList<>();
        while (bar.find()) {
            hits.add(new int[] {bar.start(), bar.end()});
            nos.add(bar.group(1));
        }
        if (hits.isEmpty()) {
            Matcher json = JSON_PHASE.matcher(digest);
            while (json.find()) {
                ContractPaymentPhase phase = new ContractPaymentPhase();
                phase.setPhase(json.group(1));
                int from = Math.max(0, json.start() - 8);
                int to = Math.min(digest.length(), json.end() + 80);
                String context = digest.substring(from, to);
                phase.setConditions(context);
                phase.setRatio(lastRatio(context));
                phase.setAmount(findAmount(context));
                phase.setSource(sourceOf(digest));
                phase.setStatus(StringUtils.hasText(phase.getRatio()) ? "TO_VERIFY" : "PARTIAL");
                phase.setConditionStatus("UNPROVEN");
                phase.setClaimStatus("NOT_CONFIRMED");
                phase.setDispute("TO_VERIFY");
                fillConditionItems(phase);
                out.add(phase);
            }
            return;
        }
        for (int i = 0; i < hits.size() && out.size() < 12; i++) {
            int end = i + 1 < hits.size() ? hits.get(i + 1)[0] : digest.length();
            String context = digest.substring(hits.get(i)[0], end).replaceAll("\\s+", " ").trim();
            if (!containsPaymentContext(context)) {
                continue;
            }
            ContractPaymentPhase phase = new ContractPaymentPhase();
            phase.setPhase(nos.get(i));
            phase.setRatio(lastRatio(context));
            phase.setAmount(findAmount(context));
            phase.setConditions(context);
            phase.setDueRule(findDueRule(context));
            phase.setSource(sourceOf(digest));
            if (StringUtils.hasText(phase.getSource())) {
                phase.getEvidencePages().add(phase.getSource());
            }
            phase.setStatus(StringUtils.hasText(phase.getRatio()) ? "TO_VERIFY" : "PARTIAL");
            phase.setConditionStatus("UNPROVEN");
            phase.setClaimStatus("NOT_CONFIRMED");
            phase.setDispute("TO_VERIFY");
            fillConditionItems(phase);
            out.add(phase);
        }
    }

    private static List<ContractPaymentPhase> dedupeByClause(List<ContractPaymentPhase> in) {
        Map<String, ContractPaymentPhase> deduped = new LinkedHashMap<>();
        for (ContractPaymentPhase phase : in) {
            if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                continue;
            }
            String key = canonicalClause(phase.getPhase());
            phase.setPhase(key);
            ContractPaymentPhase existing = deduped.get(key);
            if (existing == null) {
                deduped.put(key, phase);
            } else {
                fillBlank(existing, phase);
            }
        }
        return new ArrayList<>(deduped.values());
    }

    static String canonicalClause(String raw) {
        String parsed = clauseNo(raw);
        if (StringUtils.hasText(parsed)) {
            return parsed;
        }
        Matcher digits = Pattern.compile("([0-9]+\\.[0-9]+)").matcher(raw == null ? "" : raw);
        return digits.find() ? digits.group(1) : (raw == null ? "" : raw.replaceAll("\\s+", "").trim());
    }

    private static boolean looksLikePhaseContext(String text) {
        return text.contains("%") || text.contains("％") || text.contains("付款") || text.contains("支付") || text.contains("质保");
    }

    private static boolean containsPaymentContext(String text) {
        return text.contains("付款") || text.contains("支付") || text.contains("价款") || text.contains("质保");
    }

    private static String fileNameOf(CaseSyncSnapshot sync, int index) {
        if (sync.getAttachmentDigest() == null || index >= sync.getAttachmentDigest().size()) {
            return "合同附件";
        }
        return sourceOf(sync.getAttachmentDigest().get(index));
    }

    static String sourceOf(String digest) {
        if (!StringUtils.hasText(digest)) {
            return "合同附件";
        }
        int close = digest.indexOf('】');
        return digest.startsWith("【") && close > 1 ? digest.substring(1, close).trim() : "合同附件";
    }

    static String formatPageRange(String label, int from, int to) {
        if (from <= 0) {
            return label;
        }
        if (to > from) {
            return label + ":p." + from + "--" + to;
        }
        return label + ":p." + from;
    }

    private static String firstText(String... values) {
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v;
            }
        }
        return "";
    }

    private static void mergeIds(List<String> target, List<String> extra) {
        if (target == null || extra == null) {
            return;
        }
        for (String id : extra) {
            if (StringUtils.hasText(id) && !target.contains(id)) {
                target.add(id);
            }
        }
    }

    /** Turns a free-text clause into reviewable atomic prerequisites. */
    static void fillConditionItems(ContractPaymentPhase phase) {
        if (phase == null || (phase.getConditionItems() != null && !phase.getConditionItems().isEmpty())) return;
        String text = phase.getConditions() == null ? "" : phase.getConditions();
        List<PaymentConditionItem> items = new ArrayList<>();
        addCondition(items, text, "签约", "CONTRACT_SIGNED", phase);
        addCondition(items, text, "项目方", "UPSTREAM_PAYMENT", phase);
        addCondition(items, text, "到货", "GOODS_DELIVERED", phase);
        addCondition(items, text, "初验", "INITIAL_ACCEPTANCE", phase);
        addCondition(items, text, "终验", "FINAL_ACCEPTANCE", phase);
        addCondition(items, text, "验收", "ACCEPTANCE", phase);
        addCondition(items, text, "安装", "INSTALLATION_COMPLETED", phase);
        addCondition(items, text, "发票", "INVOICE_DELIVERED", phase);
        addCondition(items, text, "质保期", "WARRANTY_EXPIRED", phase);
        addCondition(items, text, "质量问题", "NO_UNRESOLVED_QUALITY_DEFECT", phase);
        if (items.isEmpty()) {
            String fallback = StringUtils.hasText(text) ? text : "付款触发条件待核";
            addCondition(items, fallback, fallback, "PAYMENT_CONDITION", phase);
        }
        phase.setConditionItems(items);
    }

    private static void addCondition(List<PaymentConditionItem> items, String text, String token,
            String code, ContractPaymentPhase phase) {
        if (!StringUtils.hasText(text) || !text.contains(token)) return;
        PaymentConditionItem item = new PaymentConditionItem();
        item.setCode(code);
        item.setDescription(token);
        item.setProofStatus("UNPROVEN");
        item.setEvidenceFactIds(new ArrayList<>(phase.getEvidenceFactIds() == null ? List.of() : phase.getEvidenceFactIds()));
        item.setEvidencePages(new ArrayList<>(phase.getEvidencePages() == null ? List.of() : phase.getEvidencePages()));
        items.add(item);
    }

    public static CaseSyncSnapshot shardSync(String payload, CaseSyncSnapshot fallback) {
        if (!StringUtils.hasText(payload)) {
            return fallback;
        }
        int brace = payload.indexOf('{');
        if (brace < 0) {
            return fallback;
        }
        try {
            JsonNode root = MAPPER.readTree(payload.substring(brace));
            CaseSyncSnapshot shard = new CaseSyncSnapshot();
            if (fallback != null) {
                shard.setSummary(fallback.getSummary());
                shard.setAnalysisFocus(fallback.getAnalysisFocus());
            }
            List<String> packs = new ArrayList<>();
            JsonNode packNode = root.path("attachmentFactPacks");
            if (packNode.isArray()) {
                for (JsonNode n : packNode) {
                    packs.add(n.isTextual() ? n.asText() : n.toString());
                }
            }
            List<String> digests = new ArrayList<>();
            JsonNode digestNode = root.path("attachmentOcrDigest");
            if (digestNode.isArray()) {
                for (JsonNode n : digestNode) {
                    digests.add(n.asText(""));
                }
            }
            shard.setAttachmentFactPacks(packs);
            shard.setAttachmentDigest(digests);
            return packs.isEmpty() && digests.isEmpty() ? fallback : shard;
        } catch (Exception e) {
            return fallback;
        }
    }
}
