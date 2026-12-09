package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * P03 分片 reduce：按 canonicalKey 合并重复事实/诉请，金额冲突单独保留。
 */
public final class P03FactReducer {

    private static final Pattern AMOUNT = Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)\\s*元");
    private static final Pattern DATE = Pattern.compile("20\\d{2}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日|20\\d{2}[-/]\\d{1,2}[-/]\\d{1,2}");
    private static final Pattern PHASE = Pattern.compile("([0-9]+\\.[0-9]+)\\s*条");

    private P03FactReducer() {}

    public static CaseOrganizeSnapshot reduce(List<CaseOrganizeSnapshot> parts) {
        CaseOrganizeSnapshot merged = new CaseOrganizeSnapshot();
        if (parts == null) {
            return merged;
        }
        LinkedHashSet<String> plaintiffs = new LinkedHashSet<>();
        LinkedHashSet<String> defendants = new LinkedHashSet<>();
        LinkedHashSet<String> thirdParties = new LinkedHashSet<>();
        List<String> pending = new ArrayList<>();
        LinkedHashMap<String, ContractPaymentPhase> phases = new LinkedHashMap<>();
        List<FactRecord> factRecords = new ArrayList<>();
        List<FactRecord> claimRecords = new ArrayList<>();
        for (CaseOrganizeSnapshot part : parts) {
            if (part == null) {
                continue;
            }
            addAll(plaintiffs, part.getPlaintiffs());
            addAll(defendants, part.getDefendants());
            addAll(thirdParties, part.getThirdParties());
            addAll(pending, part.getPendingChecks());
            if (!StringUtils.hasText(merged.getCauseOfAction()) && StringUtils.hasText(part.getCauseOfAction())) {
                merged.setCauseOfAction(part.getCauseOfAction());
            }
            if (!StringUtils.hasText(merged.getScenarioType()) && StringUtils.hasText(part.getScenarioType())) {
                merged.setScenarioType(part.getScenarioType());
            }
            if (part.getPaymentPhases() != null) {
                for (ContractPaymentPhase phase : part.getPaymentPhases()) {
                    if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                        continue;
                    }
                    String key = PaymentPhaseLedger.canonicalClause(phase.getPhase());
                    ContractPaymentPhase current = phases.get(key);
                    if (current == null) {
                        phase.setPhase(key);
                        phases.put(key, phase);
                    } else {
                        PaymentPhaseLedger.fillBlank(current, phase);
                    }
                }
            }
            appendRecords(factRecords, part.getFacts(), false);
            appendRecords(claimRecords, part.getClaims(), true);
        }
        MergeResult facts = mergeRecords(factRecords);
        MergeResult claims = mergeRecords(claimRecords);
        pending.addAll(facts.conflicts);
        pending.addAll(claims.conflicts);
        merged.setPlaintiffs(new ArrayList<>(plaintiffs));
        merged.setDefendants(new ArrayList<>(defendants));
        merged.setThirdParties(new ArrayList<>(thirdParties));
        merged.setFacts(facts.kept);
        merged.setClaims(claims.kept);
        merged.setPendingChecks(distinct(pending));
        phases.values().forEach(ContractClauseAtomizer::atomize);
        merged.setPaymentPhases(new ArrayList<>(phases.values()));
        return merged;
    }

    private static void appendRecords(List<FactRecord> records, List<String> lines, boolean claim) {
        if (lines == null) {
            return;
        }
        for (String line : lines) {
            if (!StringUtils.hasText(line)) {
                continue;
            }
            records.add(parse(line.trim(), claim));
        }
    }

    private static MergeResult mergeRecords(List<FactRecord> records) {
        LinkedHashMap<String, FactRecord> byKey = new LinkedHashMap<>();
        List<String> conflicts = new ArrayList<>();
        for (FactRecord rec : records) {
            FactRecord existing = byKey.get(rec.canonicalKey);
            if (existing == null) {
                byKey.put(rec.canonicalKey, rec);
                continue;
            }
            if (conflict(existing, rec)) {
                conflicts.add("CONFLICT 待核验：金额或日期不一致。原「" + clip(existing.text) + "」与「" + clip(rec.text) + "」");
                byKey.put(rec.canonicalKey + "|conflict|" + rec.amount, rec);
                continue;
            }
            existing.sources.addAll(rec.sources);
            if (rec.text.length() > existing.text.length()) {
                existing.text = rec.text;
            }
        }
        List<String> kept = new ArrayList<>();
        for (FactRecord rec : byKey.values()) {
            kept.add(rec.text);
        }
        return new MergeResult(kept, conflicts);
    }

    static FactRecord parse(String text, boolean claim) {
        FactRecord rec = new FactRecord();
        rec.text = text;
        rec.amount = first(AMOUNT, text);
        rec.date = first(DATE, text);
        rec.phase = first(PHASE, text);
        rec.sources.add(sourceOf(text));
        rec.canonicalKey = canonicalKey(text, rec, claim);
        return rec;
    }

    static String canonicalKey(String text, FactRecord rec, boolean claim) {
        String n = normalize(text);
        if (claim) {
            String type = claimType(n);
            return "CLAIM|" + type + "|" + nullToEmpty(rec.phase) + "|" + normalizeAmount(rec.amount);
        }
        if (n.contains("签订") || n.contains("签署")) {
            return "FACT|CONTRACT_SIGNED";
        }
        if (n.contains("验收") || n.contains("到货")) {
            return "FACT|ACCEPTANCE";
        }
        if (n.contains("尚欠") || n.contains("欠付") || n.contains("欠款")) {
            return "FACT|ARREARS";
        }
        if (StringUtils.hasText(rec.phase)) {
            return "FACT|PAYMENT|" + rec.phase;
        }
        return "FACT|" + n.substring(0, Math.min(24, n.length()));
    }

    private static boolean conflict(FactRecord a, FactRecord b) {
        if (StringUtils.hasText(a.amount) && StringUtils.hasText(b.amount)
                && !normalizeAmount(a.amount).equals(normalizeAmount(b.amount))) {
            return true;
        }
        return StringUtils.hasText(a.date) && StringUtils.hasText(b.date) && !a.date.equals(b.date);
    }

    private static String claimType(String n) {
        if (n.contains("利息") || n.contains("逾期")) {
            return "INTEREST";
        }
        if (n.contains("违约金")) {
            return "PENALTY";
        }
        if (n.contains("货款") || n.contains("价款") || n.contains("欠款") || n.contains("支付")) {
            return "PRINCIPAL";
        }
        return "OTHER";
    }

    private static String normalize(String text) {
        String t = text == null ? "" : text.replaceAll("\\[.*?]", "").toLowerCase(Locale.ROOT);
        return t.replaceAll("[\\s　,，。；;：:、]", "");
    }

    private static String normalizeAmount(String amount) {
        if (!StringUtils.hasText(amount)) {
            return "";
        }
        return amount.replace(",", "").replace("，", "").replace("元", "").trim();
    }

    private static String sourceOf(String text) {
        Matcher m = Pattern.compile("\\[材料:([^\\]]+)\\]").matcher(text == null ? "" : text);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String first(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text == null ? "" : text);
        return m.find() ? m.group() : "";
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }

    private static String clip(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 40 ? s : s.substring(0, 40) + "…";
    }

    private static void addAll(LinkedHashSet<String> target, List<String> values) {
        if (values != null) {
            values.stream().filter(v -> v != null && !v.isBlank()).forEach(target::add);
        }
    }

    private static void addAll(List<String> target, List<String> values) {
        if (values != null) {
            values.stream().filter(v -> v != null && !v.isBlank()).forEach(target::add);
        }
    }

    private static List<String> distinct(List<String> in) {
        return new ArrayList<>(new LinkedHashSet<>(in));
    }

    static final class FactRecord {
        String text;
        String canonicalKey;
        String amount;
        String date;
        String phase;
        LinkedHashSet<String> sources = new LinkedHashSet<>();
    }

    private record MergeResult(List<String> kept, List<String> conflicts) {}
}
