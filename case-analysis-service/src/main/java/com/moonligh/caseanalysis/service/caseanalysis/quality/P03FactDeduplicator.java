package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** P03 事实详情语义去重：纯函数，不访问模型、数据库或会话。 */
final class P03FactDeduplicator {

    private static final Pattern MATERIAL_PREFIX = Pattern.compile(
            "^\\[材料:([^·\\]]+)(?:\\s*·\\s*p\\.(\\d+))?\\]\\s*");
    private static final Pattern USER_PREFIX = Pattern.compile("^\\[用户陈述\\]\\s*");
    private static final Pattern AI_OR_FORGED_PREFIX = Pattern.compile("^\\[(?:AI归纳，待核|AI分析|文件)\\]\\s*");
    private static final Pattern CLAUSE_AT_START = Pattern.compile(
            "^\\s*(\\d{1,2}\\.\\d{1,2})(?=\\s|[，,、：:]|[\\u4e00-\\u9fff])");
    private static final Pattern CLAUSE_REF = Pattern.compile("第\\s*(\\d{1,2}\\.\\d{1,2})\\s*条");
    private static final Pattern AMOUNT = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:%|％|元|万)");
    private static final List<String> ANCILLARY_MARKERS = List.of(
            "乙方账户信息", "甲方开票信息", "开户行", "银行账号", "统一社会信用代码", "单位注册地址", "单位电话");
    private static final List<String> DELIVERY_LIMIT_MARKERS = List.of("仅能证明到货/初验", "不能单独证明终验");

    private P03FactDeduplicator() {
    }

    static List<String> deduplicate(List<String> facts) {
        if (facts == null || facts.isEmpty()) {
            return List.of();
        }
        List<FactCandidate> candidates = new ArrayList<>();
        for (String raw : facts) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            FactCandidate candidate = parse(raw.trim());
            if (candidate == null) {
                continue;
            }
            if ("AI".equals(candidate.sourceKind())) {
                continue;
            }
            if (P03FactTextPolicy.isAttachmentChromeOnly(candidate.body())) {
                continue;
            }
            if (P03FactTextPolicy.isWeakAcceptanceLabel(candidate.body())) {
                continue;
            }
            candidates.add(candidate);
        }
        Map<String, List<FactCandidate>> groups = new LinkedHashMap<>();
        for (FactCandidate candidate : candidates) {
            String key = groupKey(candidate, candidates);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(candidate);
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (List<FactCandidate> group : groups.values()) {
            out.add(mergeGroup(group).raw());
        }
        return new ArrayList<>(out);
    }

    /** Merge same-key candidates while retaining all page numbers. */
    static FactCandidate mergeGroup(List<FactCandidate> group) {
        FactCandidate best = selectBest(group);
        if (group.size() == 1) {
            return best;
        }
        LinkedHashSet<Integer> pages = new LinkedHashSet<>();
        for (FactCandidate c : group) {
            if (c.pageNo() != null && c.pageNo() > 0) {
                pages.add(c.pageNo());
            }
        }
        if (pages.size() <= 1 || best.materialName() == null) {
            return best;
        }
        String pageLabel = pages.stream().map(String::valueOf).reduce((a, b) -> a + ";" + b).orElse("");
        String rebuilt = "[材料:" + best.materialName() + " · p." + pageLabel + "] " + best.canonicalBody();
        return new FactCandidate(
                rebuilt,
                best.sourceKind(),
                best.materialName(),
                best.pageNo(),
                best.clauseNo(),
                best.body(),
                best.canonicalBody(),
                best.fingerprint(),
                best.priority());
    }

    private static FactCandidate parse(String raw) {
        String sourceKind = "MATERIAL";
        String materialName = null;
        Integer pageNo = null;
        String body = raw;

        Matcher user = USER_PREFIX.matcher(raw);
        if (user.find()) {
            sourceKind = "USER";
            body = raw.substring(user.end()).trim();
            String canonicalBody = canonicalClauseBody(body);
            return new FactCandidate(
                    raw, sourceKind, null, null, extractClauseNo(canonicalBody), body, canonicalBody,
                    fingerprint(canonicalBody), 4);
        }

        Matcher material = MATERIAL_PREFIX.matcher(raw);
        if (material.find()) {
            materialName = material.group(1).trim();
            if (material.group(2) != null) {
                pageNo = Integer.parseInt(material.group(2));
            }
            body = raw.substring(material.end()).trim();
            if (body.contains("验收存在整改/关联待核")) {
                return new FactCandidate(
                        raw, sourceKind, materialName, pageNo, null, body, body, fingerprint(body), 1);
            }
            String canonicalBody = canonicalClauseBody(body);
            String clauseNo = extractClauseNo(canonicalBody);
            int priority = scorePriority(raw, body, materialName, pageNo, clauseNo);
            return new FactCandidate(
                    raw, sourceKind, materialName, pageNo, clauseNo, body, canonicalBody,
                    fingerprint(canonicalBody), priority);
        }

        if (AI_OR_FORGED_PREFIX.matcher(raw).find()) {
            return new FactCandidate(
                    raw, "AI", null, null, null, stripBracketPrefix(raw), stripBracketPrefix(raw), "", 5);
        }

        body = stripBracketPrefix(raw);
        String canonicalBody = canonicalClauseBody(body);
        String clauseNo = extractClauseNo(canonicalBody);
        int priority = scorePriority(raw, body, materialName, pageNo, clauseNo);
        return new FactCandidate(
                raw, sourceKind, materialName, pageNo, clauseNo, body, canonicalBody,
                fingerprint(canonicalBody), priority);
    }

    private static String groupKey(FactCandidate candidate, List<FactCandidate> all) {
        if (candidate.body().contains("验收存在整改/关联待核")) {
            return "RISK|" + candidate.materialName() + "|"
                    + (candidate.pageNo() == null ? 0 : candidate.pageNo()) + "|"
                    + candidate.fingerprint();
        }
        if ("USER".equals(candidate.sourceKind())) {
            return "USER|" + P03FactTextPolicy.normalizeForDedup(candidate.canonicalBody());
        }
        if (candidate.clauseNo() != null && candidate.materialName() != null) {
            return "MATERIAL|" + candidate.materialName() + "|CLAUSE|" + candidate.clauseNo();
        }
        if (candidate.materialName() != null && candidate.pageNo() != null) {
            for (FactCandidate other : all) {
                if (other == candidate || other.materialName() == null) {
                    continue;
                }
                if (!candidate.materialName().equals(other.materialName())) {
                    continue;
                }
                if (other.pageNo() != null && !candidate.pageNo().equals(other.pageNo())) {
                    continue;
                }
                if (bodiesOverlap(candidate.canonicalBody(), other.canonicalBody())
                        || samePaymentFingerprint(candidate, other)) {
                    if (other.clauseNo() != null) {
                        return "MATERIAL|" + candidate.materialName() + "|CLAUSE|" + other.clauseNo();
                    }
                    if (candidate.clauseNo() != null) {
                        return "MATERIAL|" + candidate.materialName() + "|CLAUSE|" + candidate.clauseNo();
                    }
                    return "MATERIAL|" + candidate.materialName() + "|PAGE|" + candidate.pageNo() + "|"
                            + overlapKey(candidate.canonicalBody(), other.canonicalBody());
                }
            }
            return "MATERIAL|" + candidate.materialName() + "|PAGE|" + candidate.pageNo() + "|"
                    + candidate.fingerprint();
        }
        return "RAW|" + candidate.raw();
    }

    private static boolean bodiesOverlap(String a, String b) {
        String na = P03FactTextPolicy.normalizeForDedup(a);
        String nb = P03FactTextPolicy.normalizeForDedup(b);
        if (!StringUtils.hasText(na) || !StringUtils.hasText(nb)) {
            return false;
        }
        String shorter = na.length() <= nb.length() ? na : nb;
        String longer = na.length() > nb.length() ? na : nb;
        return longer.contains(shorter) && shorter.length() >= Math.min(20, longer.length() / 2);
    }

    private static boolean samePaymentFingerprint(FactCandidate a, FactCandidate b) {
        String fa = paymentFingerprint(a.canonicalBody());
        String fb = paymentFingerprint(b.canonicalBody());
        return StringUtils.hasText(fa) && fa.equals(fb);
    }

    private static String overlapKey(String a, String b) {
        String na = P03FactTextPolicy.normalizeForDedup(a);
        String nb = P03FactTextPolicy.normalizeForDedup(b);
        return na.length() <= nb.length() ? na : nb;
    }

    private static String paymentFingerprint(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        if (!body.matches(".*(?:付款|质保|验收|比例|元|%|％).*")) {
            return "";
        }
        Matcher m = AMOUNT.matcher(body);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            sb.append(m.group(1));
        }
        sb.append(P03FactTextPolicy.normalizeForDedup(body.replaceAll("\\d+(?:\\.\\d+)?", "")));
        return sb.toString();
    }

    private static FactCandidate selectBest(List<FactCandidate> group) {
        FactCandidate best = group.stream()
                .max(Comparator.comparingInt(P03FactDeduplicator::selectionScore))
                .orElse(group.get(0));
        String rebuilt = rebuildRaw(best);
        if (rebuilt.equals(best.raw())) {
            return best;
        }
        return new FactCandidate(
                rebuilt,
                best.sourceKind(),
                best.materialName(),
                best.pageNo(),
                best.clauseNo(),
                best.body(),
                best.canonicalBody(),
                best.fingerprint(),
                best.priority());
    }

    private static String rebuildRaw(FactCandidate candidate) {
        String body = candidate.canonicalBody();
        if ("USER".equals(candidate.sourceKind())) {
            return "[用户陈述] " + body;
        }
        if (candidate.materialName() != null) {
            String prefix = candidate.pageNo() != null && candidate.pageNo() > 0
                    ? "[材料:" + candidate.materialName() + " · p." + candidate.pageNo() + "] "
                    : "[材料:" + candidate.materialName() + "] ";
            return prefix + body;
        }
        return candidate.raw();
    }

    private static int selectionScore(FactCandidate candidate) {
        int score = candidate.priority() * 100;
        if (candidate.materialName() != null && candidate.pageNo() != null && candidate.clauseNo() != null) {
            score += 50;
        }
        if (hasAncillaryTail(candidate.body())) {
            score -= 80;
        }
        int len = candidate.canonicalBody().length();
        if (len >= 80 && len <= 900) {
            score += 20;
        } else if (len > 900) {
            score -= 10;
        }
        for (String marker : DELIVERY_LIMIT_MARKERS) {
            if (candidate.body().contains(marker)) {
                score += 30;
            }
        }
        return score;
    }

    private static boolean hasAncillaryTail(String body) {
        for (String marker : ANCILLARY_MARKERS) {
            if (body.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    static String stripAncillaryTail(String body) {
        if (!StringUtils.hasText(body)) {
            return body;
        }
        int cutAt = body.length();
        for (String marker : ANCILLARY_MARKERS) {
            int idx = body.indexOf(marker);
            if (idx >= 0 && idx < cutAt) {
                cutAt = idx;
            }
        }
        if (cutAt > 30 && cutAt < body.length()) {
            return body.substring(0, cutAt).trim();
        }
        return body;
    }

    static String canonicalClauseBody(String body) {
        return stripAncillaryTail(body == null ? "" : body.trim());
    }

    private static int scorePriority(String raw, String body, String materialName, Integer pageNo, String clauseNo) {
        if (materialName != null && pageNo != null && clauseNo != null) {
            return 3;
        }
        if (materialName != null && pageNo != null) {
            return 2;
        }
        if (raw.startsWith("[用户陈述]")) {
            return 4;
        }
        return 2;
    }

    static String extractClauseNo(String body) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        Matcher start = CLAUSE_AT_START.matcher(body);
        if (start.find()) {
            return start.group(1);
        }
        Matcher ref = CLAUSE_REF.matcher(body);
        if (ref.find()) {
            return ref.group(1);
        }
        return null;
    }

    static String fingerprint(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String stripped = P03FactTextPolicy.stripAttachmentChrome(body);
        stripped = stripped.replaceAll("\\d+\\.\\d+", "");
        return P03FactTextPolicy.normalizeForDedup(stripped);
    }

    private static String stripBracketPrefix(String fact) {
        return P03SnapshotComposer.stripBracketPrefix(fact);
    }

    record FactCandidate(
            String raw,
            String sourceKind,
            String materialName,
            Integer pageNo,
            String clauseNo,
            String body,
            String canonicalBody,
            String fingerprint,
            int priority) {}
}
