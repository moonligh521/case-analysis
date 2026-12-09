package com.moonligh.caseanalysis.infra.rag;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseHitRanker;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.SameCourtCaseRetrievalService;
import java.util.ArrayList;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 双路检索：案情查询 + 争议点查询，合并去重后按主张主题重排（可由 yml 关闭双路）。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class DualPathLegalRagService {

    private final LegalRagService legalRagService;
    private final RagProperties ragProperties;
    private final StatuteClaimAwareRanker statuteClaimAwareRanker;
    private final PkuLawProperties pkuLawProperties;
    private final CaseHitRanker caseHitRanker;
    private final CaseQueryComposer caseQueryComposer;
    private final SameCourtCaseRetrievalService sameCourtCaseRetrievalService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.tool.NodeToolPolicyResolver nodeToolPolicyResolver;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.tool.CaseAnalysisToolPolicyAdapter toolPolicyAdapter;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope executionTraceScope;

    public List<DocumentPanelItem> searchStatutesDual(String primaryQuery, List<String> issues) {
        return searchStatutesDual(primaryQuery, issues, false);
    }

    /** 历史行为补检仅扩展候选集；结果条目会带 historicalCandidate 标记。 */
    public List<DocumentPanelItem> searchStatutesDual(
            String primaryQuery, List<String> issues, boolean includeHistoricalCandidates) {
        return searchStatutesDual(primaryQuery, issues, includeHistoricalCandidates, null);
    }

    public List<DocumentPanelItem> searchStatutesDual(
            String primaryQuery, List<String> issues, boolean includeHistoricalCandidates, LocalDate behaviorDate) {
        return searchStatutesDual(primaryQuery, issues, includeHistoricalCandidates, behaviorDate, null);
    }

    /** 争议层 P05：重排后硬截断，并可关掉历史法补检。 */
    public List<DocumentPanelItem> searchStatutesDual(
            String primaryQuery, List<String> issues, RetrievalBudget budget, LocalDate behaviorDate) {
        boolean historical = budget != null && budget.historicalStatuteSupplement();
        return searchStatutesDual(primaryQuery, issues, historical, behaviorDate, budget);
    }

    private List<DocumentPanelItem> searchStatutesDual(
            String primaryQuery,
            List<String> issues,
            boolean includeHistoricalCandidates,
            LocalDate behaviorDate,
            RetrievalBudget budget) {
        enforceRetrievalPolicy();
        Map<String, DocumentPanelItem> merged = new LinkedHashMap<>();
        logDualPath("法规", "primary", primaryQuery);
        addAll(merged, legalRagService.searchStatutes(primaryQuery), true);
        if (includeHistoricalCandidates && StringUtils.hasText(primaryQuery)) {
            logDualPath("法规", "historical-candidates", primaryQuery);
            addAll(merged, legalRagService.searchStatutesIncludingHistoricalCandidates(primaryQuery, behaviorDate), true);
        }

        if (ragProperties.isDualPathEnabled() && issues != null) {
            for (String issue : issues) {
                if (!StringUtils.hasText(issue)) {
                    continue;
                }
                String issueTrim = issue.trim();
                // 争议点独立检索，避免被长案情向量淹没
                logDualPath("法规", "issue", issueTrim);
                addAll(merged, legalRagService.searchStatutes(issueTrim), true);
                if (StringUtils.hasText(primaryQuery)) {
                    String combined = primaryQuery + " " + issueTrim;
                    if (ragProperties.isDualPathEnabled()
                            && pkuLawProperties != null
                            && pkuLawProperties.isDualPathCombinedQuery()) {
                        logDualPath("法规", "combined", combined);
                        addAll(merged, legalRagService.searchStatutes(combined), true);
                    }
                }
            }
        }

        int limit = budget != null
                ? Math.max(1, budget.statuteKeep())
                : Math.max(1, ragProperties.getStatuteTopK()
                        * Math.max(1, ragProperties.getStatuteMergeMultiplier()));
        // 先对全部合并结果按主张主题重排，再截断，避免争议点好条文被插入顺序截掉
        List<DocumentPanelItem> mergedList = new ArrayList<>(merged.values());
        String rankText = buildRankText(primaryQuery, issues);
        List<DocumentPanelItem> ranked = statuteClaimAwareRanker.rerank(rankText, mergedList);
        List<DocumentPanelItem> limited = budget != null
                ? limitList(ranked, limit)
                : statuteClaimAwareRanker.limitPreservingSupporting(rankText, ranked, limit);
        log.info("双路法条检索完成，merged={}, afterRank={}, afterLimit={}",
                mergedList.size(), ranked.size(), limited.size());
        return limited;
    }

    private static String buildRankText(String primaryQuery, List<String> issues) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(primaryQuery)) {
            sb.append(primaryQuery.trim());
        }
        if (issues != null) {
            for (String issue : issues) {
                if (StringUtils.hasText(issue)) {
                    sb.append(' ').append(issue.trim());
                }
            }
        }
        return sb.toString().trim();
    }

    public List<DocumentPanelItem> searchCasesDual(String primaryQuery, List<String> issues) {
        return searchCasesDual(primaryQuery, issues, null, null);
    }

    /** 双路类案检索；doc 非空时按调用方给定的案由/争点/事实 query 重排。 */
    public List<DocumentPanelItem> searchCasesDual(
            String primaryQuery, List<String> issues, CaseAnalysisSessionDocument doc) {
        return searchCasesDual(primaryQuery, issues, doc, null);
    }

    /**
     * {@code rankContext} 用于单争点检索时的确定性排序；为空才使用全案 query。
     * 排序必须发生在最终截断前，避免先截掉对当前争点更相关的候选。
     */
    public List<DocumentPanelItem> searchCasesDual(
            String primaryQuery,
            List<String> issues,
            CaseAnalysisSessionDocument doc,
            String rankContext) {
        return searchCasesDual(primaryQuery, issues, doc, rankContext, null);
    }

    /** 争议层 P05：重排后硬截断，并可关掉同院补检。 */
    public List<DocumentPanelItem> searchCasesDual(
            String primaryQuery,
            List<String> issues,
            CaseAnalysisSessionDocument doc,
            String rankContext,
            RetrievalBudget budget) {
        enforceRetrievalPolicy();
        Map<String, DocumentPanelItem> map = new LinkedHashMap<>();
        if (!ragProperties.isDualPathEnabled() || issues == null || issues.isEmpty()) {
            logDualPath("案例", "primary-only", primaryQuery);
            addAll(map, legalRagService.searchCases(primaryQuery), false);
        } else {
            logDualPath("案例", "primary", primaryQuery);
            addAll(map, legalRagService.searchCases(primaryQuery), false);
            for (String issue : issues) {
                if (!StringUtils.hasText(issue)) {
                    continue;
                }
                String issueTrim = issue.trim();
                logDualPath("案例", "issue", issueTrim);
                addAll(map, legalRagService.searchCases(issueTrim), false);
                if (StringUtils.hasText(primaryQuery) && pkuLawProperties.isDualPathCombinedQuery()) {
                    String q = primaryQuery + " " + issueTrim;
                    logDualPath("案例", "combined", q);
                    addAll(map, legalRagService.searchCases(q), false);
                }
            }
        }
        if (doc != null && (budget == null || budget.sameCourtCases())) {
            List<DocumentPanelItem> sameCourt = sameCourtCaseRetrievalService.retrieveForSimilarCases(doc);
            if (!sameCourt.isEmpty()) {
                if (doc.getSync() != null && StringUtils.hasText(doc.getSync().getJudge())) {
                    sameCourt = SameCourtCaseRetrievalService.preferSameJudge(
                            sameCourt,
                            doc.getSync().getJudge(),
                            pkuLawProperties.getCaseSameJudgeMin(),
                            pkuLawProperties.getSameCourtCaseTopK());
                }
                log.info("北大法宝 [双路] 案例检索 path=same-court size={}", sameCourt.size());
                addAll(map, sameCourt, false);
            }
        }
        List<DocumentPanelItem> merged = new ArrayList<>(map.values());
        String rankText = StringUtils.hasText(rankContext)
                ? rankContext.trim()
                : (doc != null
                        ? caseQueryComposer.similarCaseQuery(doc, null)
                        : buildRankText(primaryQuery, issues));
        int limit = budget != null
                ? Math.max(1, budget.caseKeep())
                : Math.max(1, ragProperties.getCaseTopK()
                        * Math.max(1, ragProperties.getCaseMergeMultiplier()));
        return caseHitRanker.rerank(doc, merged, rankText, limit);
    }

    private static List<DocumentPanelItem> truncate(Map<String, DocumentPanelItem> merged, int limit) {
        List<DocumentPanelItem> out = new ArrayList<>(merged.values());
        return limitList(out, limit);
    }

    private static List<DocumentPanelItem> limitList(List<DocumentPanelItem> items, int limit) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        if (items.size() <= limit) {
            return new ArrayList<>(items);
        }
        return new ArrayList<>(items.subList(0, limit));
    }

    private static void addAll(Map<String, DocumentPanelItem> merged,
                               List<DocumentPanelItem> items,
                               boolean statute) {
        if (items == null) {
            return;
        }
        for (DocumentPanelItem item : items) {
            if (item == null) {
                continue;
            }
            String key = statute ? statuteKey(item) : caseKey(item);
            merged.putIfAbsent(key, item);
        }
    }

    private static String statuteKey(DocumentPanelItem item) {
        if (item.getChunkId() != null) {
            return "c:" + item.getChunkId();
        }
        return "s:" + nullToEmpty(item.getName()) + "|" + nullToEmpty(item.getArticleNo())
                + "|" + prefix(item.getContent(), 80);
    }

    private static String caseKey(DocumentPanelItem item) {
        if (item.getChunkId() != null) {
            return "c:" + item.getChunkId();
        }
        if (StringUtils.hasText(item.getCaseNo())) {
            return "n:" + item.getCaseNo();
        }
        return "t:" + nullToEmpty(item.getTitle()) + "|" + prefix(item.getSummary(), 80);
    }

    private static String prefix(String s, int n) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private void enforceRetrievalPolicy() {
        if (toolPolicyAdapter != null) {
            toolPolicyAdapter.requireRetrieval();
            return;
        }
        if (nodeToolPolicyResolver == null) {
            return;
        }
        String node = executionTraceScope == null ? null : executionTraceScope.current().nodeCode();
        nodeToolPolicyResolver.requireRetrieval(node);
    }

    private void logDualPath(String kind, String path, String query) {
        if (!log.isInfoEnabled()) {
            return;
        }
        String q = query == null ? "" : query.trim().replaceAll("\\s+", " ");
        if (q.length() > 400) {
            q = q.substring(0, 400) + "…(" + query.trim().length() + "字)";
        }
        log.info("北大法宝 [双路] {}检索 path={} query={}", kind, path, q);
    }
}
