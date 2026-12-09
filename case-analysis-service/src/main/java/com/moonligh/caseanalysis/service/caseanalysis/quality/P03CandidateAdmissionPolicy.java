package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 模型事实进入 AI_CANDIDATE 前的统一准入门。
 */
@Slf4j
@Component
public class P03CandidateAdmissionPolicy {

    private static final Pattern BRACKET_PREFIX = Pattern.compile("^\\[[^\\]]+\\]\\s*");
    private static final List<String> METADATA_MARKERS = List.of(
            "承办法院", "法院填写", "承办法官", "法官填写", "案号", "审判长", "书记员");
    private static final List<String> FINAL_ACCEPTANCE_DOUBT_MARKERS = List.of(
            "尚无", "未有", "未提供", "未提交", "未能", "不能认定", "无法认定", "待核", "待补", "无证明", "缺少",
            "未载明", "不能单独证明");
    private static final List<String> AFFIRMATIVE_ACCEPTANCE_MARKERS = List.of(
            "终验合格", "验收合格", "验收完成", "验收已完成", "履行完毕", "竣工验收合格");
    private static final List<String> SUMMARY_SLOTS = List.of(
            "签订", "订立", "双方", "甲方", "乙方", "合同", "项目", "总价", "价款", "分期", "四期", "付款",
            "服务", "租赁", "租期", "租金", "委托", "结算", "期限");

    private final ContractEvidenceTopicClassifier topicClassifier;
    private final P03CandidateAdmissionProperties properties;

    public P03CandidateAdmissionPolicy() {
        this(new ContractEvidenceTopicClassifier(), new P03CandidateAdmissionProperties());
    }

    @Autowired
    public P03CandidateAdmissionPolicy(
            ContractEvidenceTopicClassifier topicClassifier,
            P03CandidateAdmissionProperties properties) {
        this.topicClassifier = topicClassifier == null
                ? new ContractEvidenceTopicClassifier() : topicClassifier;
        this.properties = properties == null
                ? new P03CandidateAdmissionProperties() : properties;
    }

    public P03CandidateAdmission assess(String raw, P03CandidateContext context) {
        P03CandidateContext ctx = context == null ? P03CandidateContext.empty() : context;
        String text = normalize(stripDisplayPrefix(raw));
        if (!StringUtils.hasText(text)) {
            return finish(P03CandidateAdmission.drop(text, "EMPTY"));
        }
        if (P03FactTextPolicy.isAttachmentChromeOnly(text)) {
            return finish(P03CandidateAdmission.drop(text, "ATTACHMENT_CHROME"));
        }
        if (isMetadataOnly(text, ctx)) {
            return finish(P03CandidateAdmission.drop(text, ContractEvidenceTopic.PROCEDURAL_METADATA, "METADATA_ONLY"));
        }
        if (isUnsafeAcceptanceConclusion(text, ctx.ledgerFacts())) {
            return finish(P03CandidateAdmission.drop(text, "UNSAFE_ACCEPTANCE"));
        }
        if (isCoveredBySummary(text, ctx.syncSummary())) {
            return finish(P03CandidateAdmission.drop(text, "SYNC_SUMMARY_DUPLICATE"));
        }
        if (isCoveredByDisplayedFacts(text, ctx.displayedFacts())) {
            return finish(P03CandidateAdmission.drop(text, "DISPLAYED_FACT_DUPLICATE"));
        }
        String checkId = findDeterministicTarget(text, ctx.deterministicChecks());
        if (checkId != null) {
            return finish(P03CandidateAdmission.merge(text, checkId, "MERGED_TO_DETERMINISTIC"));
        }
        if (isCoveredByLedger(text, ctx.ledgerFacts())) {
            return finish(P03CandidateAdmission.drop(text, "LEDGER_DUPLICATE"));
        }
        ContractEvidenceTopic topic = classifyTopic(text);
        if (topic == ContractEvidenceTopic.PROCEDURAL_METADATA || topic == ContractEvidenceTopic.OTHER) {
            return finish(P03CandidateAdmission.drop(text, topic, "OUT_OF_SCOPE"));
        }
        return finish(P03CandidateAdmission.admit(text, topic, "NOVEL_MATERIAL"));
    }

    ContractEvidenceTopic classifyTopic(String text) {
        return topicClassifier.classify(text);
    }

    boolean isMetadataOnly(String text, P03CandidateContext context) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String n = text.toLowerCase(Locale.ROOT);
        boolean markerHit = METADATA_MARKERS.stream().anyMatch(n::contains)
                || n.contains("法院") && (n.contains("填写") || n.contains("承办"))
                || n.contains("法官") && (n.contains("填写") || n.contains("承办"));
        if (!markerHit) {
            return topicClassifier.classify(text) == ContractEvidenceTopic.PROCEDURAL_METADATA;
        }
        // 含元数据语义词时：若带 court/judge 字段值，或整句无合同争点实质，均拒绝。
        // 当前 string 粒度下，混合元数据候选直接拒绝。
        String court = context == null ? null : context.court();
        String judge = context == null ? null : context.judge();
        if (StringUtils.hasText(court) && text.contains(court.trim())) {
            return true;
        }
        if (StringUtils.hasText(judge) && text.contains(judge.trim())) {
            return true;
        }
        return true;
    }

    boolean isCoveredBySummary(String text, String summary) {
        return isCoveredByExisting(text, summary, List.of(), properties.getSummaryJaccardThreshold());
    }

    boolean isCoveredByDisplayedFacts(String text, List<String> facts) {
        return isCoveredByExisting(text, null, facts, properties.getDisplayedFactJaccardThreshold());
    }

    boolean isCoveredByLedger(String text, List<EvidenceFact> facts) {
        if (facts == null || facts.isEmpty() || !StringUtils.hasText(text)) {
            return false;
        }
        String normalizedBody = P03FactTextPolicy.normalizeForDedup(text);
        Set<String> tokens = PendingCheckSemanticRouter.tokens(text);
        for (EvidenceFact fact : facts) {
            if (fact == null || !StringUtils.hasText(fact.text())) {
                continue;
            }
            String normalizedLedger = P03FactTextPolicy.normalizeForDedup(fact.text());
            if (normalizedBody.equals(normalizedLedger)
                    || normalizedLedger.contains(normalizedBody)
                    || normalizedBody.contains(normalizedLedger)) {
                return true;
            }
            if (PendingCheckSemanticRouter.jaccard(tokens, PendingCheckSemanticRouter.tokens(fact.text()))
                    >= properties.getDisplayedFactJaccardThreshold()) {
                return true;
            }
        }
        return false;
    }

    String findDeterministicTarget(String text, List<PendingCheck> checks) {
        if (checks == null || checks.isEmpty()) {
            return null;
        }
        String matched = PendingCheckSemanticRouter.matchDeterministicTopic(text);
        if (matched == null) {
            return null;
        }
        for (PendingCheck check : checks) {
            if (check != null && matched.equals(check.getCheckId())) {
                return matched;
            }
        }
        return null;
    }

    boolean isCoveredByExisting(
            String candidate, String syncSummary, List<String> displayedFacts, double jaccardThreshold) {
        String cand = P03FactTextPolicy.normalizeForDedup(stripDisplayPrefix(candidate));
        if (!StringUtils.hasText(cand)) {
            return false;
        }
        if (StringUtils.hasText(syncSummary)) {
            String sum = P03FactTextPolicy.normalizeForDedup(syncSummary);
            if (equalsOrContains(cand, sum)
                    || PendingCheckSemanticRouter.jaccard(
                                    PendingCheckSemanticRouter.tokens(candidate),
                                    PendingCheckSemanticRouter.tokens(syncSummary))
                            >= jaccardThreshold
                    || matchesContractSummaryPattern(cand, sum)) {
                return true;
            }
        }
        if (displayedFacts != null) {
            for (String fact : displayedFacts) {
                if (!StringUtils.hasText(fact)) {
                    continue;
                }
                String body = P03FactTextPolicy.normalizeForDedup(stripDisplayPrefix(fact));
                if (equalsOrContains(cand, body)
                        || PendingCheckSemanticRouter.jaccard(
                                        PendingCheckSemanticRouter.tokens(candidate),
                                        PendingCheckSemanticRouter.tokens(fact))
                                >= jaccardThreshold) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesContractSummaryPattern(String candidate, String summary) {
        if (!StringUtils.hasText(summary) || summary.length() < 20) {
            return false;
        }
        int hit = 0;
        for (String slot : SUMMARY_SLOTS) {
            if (candidate.contains(slot) && summary.contains(slot)) {
                hit++;
            }
        }
        return hit >= 3 && candidate.length() <= summary.length() + 40;
    }

    private static boolean equalsOrContains(String a, String b) {
        if (!StringUtils.hasText(a) || !StringUtils.hasText(b)) {
            return false;
        }
        return a.equals(b) || a.contains(b) || b.contains(a);
    }

    private static boolean containsAny(String text, String... markers) {
        for (String m : markers) {
            if (text.contains(m)) {
                return true;
            }
        }
        return false;
    }

    private boolean isUnsafeAcceptanceConclusion(String text, List<EvidenceFact> ledgerFacts) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        boolean affirmative = false;
        for (String marker : AFFIRMATIVE_ACCEPTANCE_MARKERS) {
            if (text.contains(marker)) {
                affirmative = true;
                break;
            }
        }
        if (!affirmative) {
            return false;
        }
        for (String doubt : FINAL_ACCEPTANCE_DOUBT_MARKERS) {
            if (text.contains(doubt)) {
                return false;
            }
        }
        boolean hasRisk = ledgerFacts != null && ledgerFacts.stream()
                .anyMatch(f -> f != null && "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()));
        return hasRisk || !hasStrictLedgerAnchor(text, ledgerFacts);
    }

    private static boolean hasStrictLedgerAnchor(String body, List<EvidenceFact> ledgerFacts) {
        if (ledgerFacts == null) {
            return false;
        }
        String normalizedBody = P03FactTextPolicy.normalizeForDedup(body);
        return ledgerFacts.stream()
                .filter(f -> f != null && "CONFIRMED".equals(f.status()) && f.text() != null)
                .anyMatch(f -> {
                    String ledger = P03FactTextPolicy.normalizeForDedup(f.text());
                    String key = ledger.length() > 12 ? ledger.substring(0, 12) : ledger;
                    return StringUtils.hasText(key) && normalizedBody.contains(key);
                });
    }

    static String stripDisplayPrefix(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String t = raw.trim();
        t = t.replaceFirst("^\\[(?:AI归纳，待核|AI分析|待补证|AI归纳|冲突待核|待核|文件)\\]\\s*", "");
        Matcher m = BRACKET_PREFIX.matcher(t);
        if (m.find()) {
            t = t.substring(m.end());
        }
        return t.trim();
    }

    static String normalize(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private P03CandidateAdmission finish(P03CandidateAdmission admission) {
        PendingCheckMetrics.recordCandidateAdmission(
                admission.decision().name(),
                admission.reason(),
                admission.topic() == null ? "none" : admission.topic().name());
        if (admission.decision() == P03CandidateAdmission.Decision.DROP) {
            PendingCheckMetrics.recordCandidateSuppressed(admission.reason());
        } else if (admission.decision() == P03CandidateAdmission.Decision.MERGE_DETERMINISTIC) {
            PendingCheckMetrics.recordCandidateMerged(admission.targetCheckId());
        }
        if (properties.isShadowLogEnabled() || log.isDebugEnabled()) {
            log.info(
                    "P03 candidate admission decision={} reason={} topic={} hash={}",
                    admission.decision(),
                    admission.reason(),
                    admission.topic(),
                    sha256Prefix(admission.normalizedText()));
        }
        return admission;
    }

    static String sha256Prefix(String text) {
        if (!StringUtils.hasText(text)) {
            return "empty";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 12);
        } catch (Exception e) {
            return "hash_err";
        }
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public boolean isShadowLogEnabled() {
        return properties.isShadowLogEnabled();
    }
}
