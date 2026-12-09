package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawMcpInvocationLog;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawStatuteSearchService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 法规候选状态机（唯一业务 state）：
 * CANDIDATE → CONTENT_RESOLVED → AUTHORITY_VALIDATED → ISSUE_RELEVANCE_VALIDATED → CITABLE_FOR_P07
 * ↘ RETRY_PENDING | REJECTED | TECHNICAL_FAILED | MANUAL_REQUIRED
 * 历史 EXACT_ARTICLE_RESOLVED 仅兼容读取，下次运行必须重新校验效力与争点相关性。
 */
@Component
public class StatuteResolutionTaskRunner {
    private final PkuLawStatuteSearchService statuteSearchService;
    @Autowired(required = false)
    private StatuteArticleCandidateSuggester articleCandidateSuggester;
    @Autowired(required = false)
    private RuleBasedStatuteArticleCandidateSuggester ruleBasedArticleCandidateSuggester;
    @Autowired(required = false)
    private com.moonligh.caseanalysis.infra.caseanalysis.execution.ToolInvocationObserver toolInvocationObserver;

    public StatuteResolutionTaskRunner(PkuLawStatuteSearchService statuteSearchService) {
        this(statuteSearchService, null);
    }

    @Autowired
    public StatuteResolutionTaskRunner(
            PkuLawStatuteSearchService statuteSearchService,
            @Autowired(required = false) StatuteArticleCandidateSuggester articleCandidateSuggester) {
        this.statuteSearchService = statuteSearchService;
        this.articleCandidateSuggester = articleCandidateSuggester;
    }

    public void runPending(CaseAnalysisSessionDocument doc) {
        runPending(doc, false);
    }

    public void runPending(CaseAnalysisSessionDocument doc, boolean asyncRepair) {
        if (doc == null || doc.getStatuteResolutionTasks() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<DocumentPanelItem> merged = new ArrayList<>(doc.getStatuteHits() == null ? List.of() : doc.getStatuteHits());
        Map<String, StatuteResolutionTask> byKey = new LinkedHashMap<>();
        for (StatuteResolutionTask task : doc.getStatuteResolutionTasks()) {
            if (task == null) continue;
            migrateLegacyState(task);
            String key = StringUtils.hasText(task.getIdempotencyKey())
                    ? task.getIdempotencyKey()
                    : StatuteCandidateNormalizer.idempotencyKey(
                            task.getRetrievalRunId(), task.getLawName(), task.getArticleNo(), task.getPlanId());
            task.setIdempotencyKey(key);
            if (byKey.containsKey(key) && isTerminal(byKey.get(key))) continue;
            byKey.putIfAbsent(key, task);
            if (asyncRepair && !"RETRY_PENDING".equals(task.getState())) continue;
            if (!StatuteResolutionPolicy.isRunnable(task, now)) continue;
            if (!StringUtils.hasText(task.getLawName())) {
                task.setState("REJECTED");
                task.setCitationState("REJECTED");
                task.setLastErrorCode("NO_LAW_TITLE");
                task.setUpdatedAt(now);
                continue;
            }
            int attempt = task.getAttempt() == null ? 0 : task.getAttempt();
            task.setAttempt(attempt + 1);
            task.setUpdatedAt(now);
            PkuLawMcpInvocationLog.bind(task.getRetrievalRunId(), task.getPlanId(), task.getIssueId(), "P04");
            try {
                resolveOne(task, merged, now);
            } finally {
                appendInvocations(doc, PkuLawMcpInvocationLog.drainEvents());
                PkuLawMcpInvocationLog.clear();
            }
        }
        doc.setStatuteHits(merged);
    }

    /** 历史 EXACT_ARTICLE_RESOLVED → CONTENT_RESOLVED，强制重跑效力/争点校验。 */
    static void migrateLegacyState(StatuteResolutionTask task) {
        if (task == null) return;
        if ("EXACT_ARTICLE_RESOLVED".equals(task.getState())
                || "EXACT_ARTICLE_PENDING".equals(task.getState())
                || "LAW_SOURCE_NORMALIZING".equals(task.getState())
                || "ARTICLE_NUMBER_MISSING".equals(task.getState())
                || "BUSINESS_UNRESOLVED".equals(task.getState())) {
            if ("EXACT_ARTICLE_RESOLVED".equals(task.getState())) {
                task.setState("CONTENT_RESOLVED");
                task.setCitationState("CONTENT_RESOLVED");
                task.setLastErrorCode("LEGACY_EXACT_NEEDS_REVALIDATE");
            } else if ("BUSINESS_UNRESOLVED".equals(task.getState())) {
                task.setState("REJECTED");
                task.setCitationState("REJECTED");
            } else if (!"RETRY_PENDING".equals(task.getState())) {
                if (!StringUtils.hasText(task.getState()) || "CANDIDATE".equals(task.getCitationState())) {
                    task.setState("CANDIDATE");
                }
            }
        }
        if (!StringUtils.hasText(task.getCitationState())) {
            task.setCitationState(task.getState());
        }
    }

    private void resolveOne(StatuteResolutionTask task, List<DocumentPanelItem> merged, LocalDateTime now) {
        if ("RETRIEVAL_GAP".equals(task.getState())) {
            task.setState("CANDIDATE");
            task.setCitationState("CANDIDATE");
        }
        DocumentPanelItem item = null;
        if (!StringUtils.hasText(task.getArticleNo())
                || "CANDIDATE".equals(task.getState())
                || "CONTENT_RESOLVED".equals(task.getState()) && !hasMergedExact(merged, task)) {
            if (!StringUtils.hasText(task.getArticleNo())) {
                task.setLastTool("get_law_list");
                String fulltext = StringUtils.hasText(task.getStatuteQuery()) ? task.getStatuteQuery() : "";
                if (!StringUtils.hasText(fulltext)) {
                    fulltext = StringUtils.hasText(task.getIssueTitle()) ? task.getIssueTitle() : "";
                }
                List<DocumentPanelItem> candidates = statuteSearchService.findLawCandidates(
                        task.getLawName(), fulltext, StringUtils.hasText(task.getEffectiveness()) ? task.getEffectiveness() : "法律");
                DocumentPanelItem candidate = firstWithArticle(candidates);
                if (candidate == null) candidate = suggestAndVerify(task);
                if (candidate == null || !StringUtils.hasText(candidate.getArticleNo())) {
                    StatuteResolutionPolicy.markRetry(task, candidates == null || candidates.isEmpty()
                            ? "LAW_LIST_EMPTY" : "NO_ARTICLE_NUMBER", now);
                    return;
                }
                task.setLawName(StringUtils.hasText(candidate.getName()) ? candidate.getName() : task.getLawName());
                task.setArticleNo(candidate.getArticleNo());
                item = candidate;
            }
        }
        if (!StringUtils.hasText(task.getArticleNo()) || task.getArticleNo().contains("之")
                || !task.getArticleNo().matches(".*\\d+.*")) {
            StatuteResolutionPolicy.markRetry(task, "ARTICLE_NUMBER_UNPARSABLE", now);
            return;
        }
        if (item == null || !StringUtils.hasText(item.getContent())) {
            task.setLastTool("get_law_item_content");
            try {
                var exact = statuteSearchService.findExactArticle(task.getLawName(), task.getArticleNo());
                if (exact.isEmpty()) {
                    StatuteResolutionPolicy.markRetry(task, "EXACT_LOOKUP_EMPTY", now);
                    return;
                }
                item = exact.get();
            } catch (Exception e) {
                StatuteResolutionPolicy.markRetry(task, "EXACT_LOOKUP_TIMEOUT", now);
                return;
            }
        }
        String reason = StatuteCandidateNormalizer.reasonCode(
                task.getLawName(), task.getArticleNo(), item, task.getStatuteQuery());
        if (reason != null) {
            StatuteResolutionPolicy.markRetry(task, reason, now);
            return;
        }
        task.setState("CONTENT_RESOLVED");
        task.setCitationState("CONTENT_RESOLVED");

        if (!authorityOk(item, task)) {
            task.setState("REJECTED");
            task.setCitationState("REJECTED");
            task.setLastErrorCode("AUTHORITY_REJECTED");
            task.setNextRetryAt(null);
            return;
        }
        task.setState("AUTHORITY_VALIDATED");
        task.setCitationState("AUTHORITY_VALIDATED");

        if (!issueRelevant(item, task)) {
            task.setState("REJECTED");
            task.setCitationState("REJECTED");
            task.setLastErrorCode("ISSUE_IRRELEVANT");
            task.setNextRetryAt(null);
            return;
        }
        task.setState("ISSUE_RELEVANCE_VALIDATED");
        task.setCitationState("ISSUE_RELEVANCE_VALIDATED");

        merged.removeIf(existing -> existing != null
                && task.getLawName().equals(existing.getName())
                && task.getArticleNo().equals(existing.getArticleNo()));
        merged.add(item);
        task.setState("SNAPSHOT_FROZEN");
        task.setCitationState("SNAPSHOT_FROZEN");
        task.setLastErrorCode(null);
        task.setNextRetryAt(null);
    }

    private static boolean hasMergedExact(List<DocumentPanelItem> merged, StatuteResolutionTask task) {
        return merged.stream().anyMatch(v -> v != null
                && task.getLawName().equals(v.getName())
                && task.getArticleNo().equals(v.getArticleNo())
                && StringUtils.hasText(v.getContent()));
    }

    private static boolean authorityOk(DocumentPanelItem item, StatuteResolutionTask task) {
        String blob = ((item.getName() == null ? "" : item.getName()) + " "
                + (item.getContent() == null ? "" : item.getContent()) + " "
                + (task.getEffectiveness() == null ? "" : task.getEffectiveness())).toLowerCase(Locale.ROOT);
        if (blob.contains("草案") || blob.contains("征求意见") || blob.contains("失效") || blob.contains("废止")) {
            return false;
        }
        return StringUtils.hasText(item.getContent()) && item.getContent().trim().length() >= 8;
    }

    private static boolean issueRelevant(DocumentPanelItem item, StatuteResolutionTask task) {
        if (StringUtils.hasText(task.getIssueId()) || StringUtils.hasText(task.getIssueTitle())
                || StringUtils.hasText(task.getStatuteQuery())) {
            String content = (item.getContent() == null ? "" : item.getContent())
                    + " " + (item.getName() == null ? "" : item.getName());
            String query = ((task.getStatuteQuery() == null ? "" : task.getStatuteQuery()) + " "
                    + (task.getIssueTitle() == null ? "" : task.getIssueTitle())).trim();
            if (!StringUtils.hasText(query)) return true;
            if (query.contains("合同") && content.contains("合同")) return true;
            if (query.contains("价款") && (content.contains("价款") || content.contains("支付"))) return true;
            if ((query.contains("付款") || query.contains("支付"))
                    && (content.contains("价款") || content.contains("支付") || content.contains("付款"))) return true;
            String[] tokens = query.split("[\\s,，、；;]+");
            int hits = 0;
            for (String token : tokens) {
                if (token.length() < 2) continue;
                if (content.contains(token)) hits++;
            }
            return hits > 0;
        }
        return false;
    }

    private DocumentPanelItem suggestAndVerify(StatuteResolutionTask task) {
        DocumentPanelItem fromRules = verifySuggestions(
                ruleBasedArticleCandidateSuggester == null ? List.of()
                        : ruleBasedArticleCandidateSuggester.suggest(task.getLawName(), task.getStatuteQuery(), task.getIssueTitle()),
                task);
        if (fromRules != null) return fromRules;
        if (articleCandidateSuggester == null) return null;
        return verifySuggestions(
                articleCandidateSuggester.suggest(task.getLawName(), task.getStatuteQuery(), task.getIssueTitle()),
                task);
    }

    private DocumentPanelItem verifySuggestions(List<StatuteArticleCandidateSuggester.Candidate> suggestions,
            StatuteResolutionTask task) {
        if (suggestions == null) return null;
        for (StatuteArticleCandidateSuggester.Candidate suggestion : suggestions) {
            if (suggestion == null || !StringUtils.hasText(suggestion.articleNo())) continue;
            String title = StringUtils.hasText(suggestion.lawName()) ? suggestion.lawName() : task.getLawName();
            var verified = statuteSearchService.findExactArticle(title, suggestion.articleNo());
            if (verified.isPresent()
                    && StatuteCandidateNormalizer.reasonCode(title, suggestion.articleNo(), verified.get(), task.getStatuteQuery()) == null) {
                return verified.get();
            }
        }
        return null;
    }

    private static DocumentPanelItem firstWithArticle(List<DocumentPanelItem> candidates) {
        if (candidates == null) return null;
        return candidates.stream()
                .filter(v -> v != null && StringUtils.hasText(v.getArticleNo()))
                .findFirst()
                .orElse(null);
    }

    private static boolean isTerminal(StatuteResolutionTask task) {
        String state = task.getState();
        return "CITABLE_FOR_P07".equals(state)
                || "SNAPSHOT_FROZEN".equals(state)
                || "TECHNICAL_FAILED".equals(state)
                || "REJECTED".equals(state)
                || "MANUAL_REQUIRED".equals(state);
    }

    private void appendInvocations(
            CaseAnalysisSessionDocument doc, List<PkuLawMcpInvocationLog.InvocationEvent> events) {
        if (doc.getMcpInvocationRecords() == null) {
            doc.setMcpInvocationRecords(new ArrayList<>());
        }
        doc.getMcpInvocationRecords().addAll(observe(McpInvocationRecorder.fromEvents(events, "P04")));
    }

    private java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord> observe(
            java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord> records) {
        if (toolInvocationObserver != null) {
            toolInvocationObserver.observe(records);
        }
        return records;
    }
}
