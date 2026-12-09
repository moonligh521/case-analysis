package com.moonligh.caseanalysis.service.caseanalysis.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.McpInvocationRecorder;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawMcpInvocationLog;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.infra.rag.RetrievalBudget;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LawApplyHitFilter;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.BehaviorTimeDetector;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.LegalRetrievalPlanner;
import java.util.ArrayList;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 法规/案例检索工具：类案与法规 query 分路组装。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class LegalRetrievalTools {

    private final DualPathLegalRagService dualPathLegalRagService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.infra.caseanalysis.execution.ToolInvocationObserver toolInvocationObserver;
    private final PkuLawProperties pkuLawProperties;
    private final CaseQueryComposer caseQueryComposer;
    private final LegalRetrievalPlanner legalRetrievalPlanner;
    private final ObjectMapper objectMapper;

    /** 会话级检索：法规/类案使用已冻结计划；无计划时才现场编排。 */
    public RetrievalHits retrieve(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, String mode) {
        LegalRetrievalPlan frozen = findFrozenPlan(doc, dispute);
        return retrieve(doc, dispute, mode, frozen);
    }

    public RetrievalHits retrieve(
            CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, String mode, LegalRetrievalPlan frozenPlan) {
        String m = StringUtils.hasText(mode) ? mode.trim().toLowerCase() : "both";
        boolean wantStatute = "statute".equals(m) || "both".equals(m);
        boolean wantCase = "case".equals(m) || "both".equals(m);
        LegalRetrievalPlan plan = frozenPlan != null ? frozenPlan : legalRetrievalPlanner.plan(doc, dispute);
        String statuteQ = wantStatute ? plan.getStatuteQuery() : "";
        String caseQ = wantCase ? plan.getCaseQuery() : "";
        LocalDate behaviorDate = BehaviorTimeDetector.earliestPastBehaviorDate(doc).orElse(null);
        RetrievalBudget budget = RetrievalBudget.disputeElaborate();
        boolean historicalSupplement = budget.historicalStatuteSupplement()
                && wantStatute
                && pkuLawProperties.isHistoricalStatuteSupplementEnabled()
                && behaviorDate != null;
        long t0 = System.currentTimeMillis();
        PkuLawMcpInvocationLog.beginBatch();
        PkuLawMcpInvocationLog.bind(plan.getRetrievalRunId(), plan.getPlanId(), plan.getIssueId(), "P04");
        CaseAnalysisInvocationLog.thirdPartyStart(
                "法规案例检索",
                "mode=" + m
                        + " statuteQuery=" + CaseAnalysisInvocationLog.preview(statuteQ)
                        + " caseQuery=" + CaseAnalysisInvocationLog.preview(caseQ)
                        + " historicalStatuteSupplement=" + historicalSupplement
                        + " behaviorDate=" + behaviorDate);
        List<DocumentPanelItem> statutes = new ArrayList<>();
        List<DocumentPanelItem> cases = new ArrayList<>();
        List<String> noIssues = List.of();
        try {
            if (wantStatute && wantCase && pkuLawProperties.isStatuteCaseParallel()) {
                ExecutorService pool = Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "pkulaw-statute-case");
                    t.setDaemon(true);
                    return t;
                });
                try {
                    CompletableFuture<List<DocumentPanelItem>> sf = CompletableFuture.supplyAsync(
                            () -> dualPathLegalRagService.searchStatutesDual(
                                    statuteQ, noIssues, budget, behaviorDate), pool);
                    CompletableFuture<List<DocumentPanelItem>> cf = CompletableFuture.supplyAsync(
                            () -> searchCasesRanked(doc, caseQ, budget), pool);
                    statutes = sf.join();
                    cases = cf.join();
                } finally {
                    pool.shutdownNow();
                }
            } else {
                if (wantStatute) {
                    statutes = dualPathLegalRagService.searchStatutesDual(
                            statuteQ, noIssues, budget, behaviorDate);
                }
                if (wantCase) {
                    cases = searchCasesRanked(doc, caseQ, budget);
                }
            }
            int mcpCalls = PkuLawMcpInvocationLog.endBatch();
            List<McpInvocationRecord> invocations = McpInvocationRecorder.fromEvents(PkuLawMcpInvocationLog.drainEvents(), "P04");
            int verifiedStatutes = LawApplyHitFilter.filterVerifiedStatutes(statutes).size();
            int auditableCases = LawApplyHitFilter.filterCases(cases).size();
            for (McpInvocationRecord record : invocations) {
                if (record.getMcpCalls() == null) {
                    record.setMcpCalls(1);
                }
                if (!"SUCCESS".equals(record.getTransportStatus())) {
                    record.setParsedCount(0);
                    record.setAcceptedCount(0);
                    if (!record.getRejectionCodes().contains("MCP_TRANSPORT_FAILED")) {
                        record.getRejectionCodes().add("MCP_TRANSPORT_FAILED");
                    }
                    continue;
                }
                if ("search_article".equals(record.getTool()) || "get_law_list".equals(record.getTool())
                        || "get_law_item_content".equals(record.getTool())) {
                    record.setParsedCount(statutes.size());
                    record.setAcceptedCount(verifiedStatutes);
                    if (statutes.size() > verifiedStatutes && !record.getRejectionCodes().contains("NO_VERIFIED_ARTICLE")) {
                        record.getRejectionCodes().add("NO_VERIFIED_ARTICLE");
                    }
                } else if ("search_case".equals(record.getTool()) || "get_case_list".equals(record.getTool())) {
                    record.setParsedCount(cases.size());
                    record.setAcceptedCount(auditableCases);
                    if (cases.size() > auditableCases && !record.getRejectionCodes().contains("NO_AUDITABLE_CASE")) {
                        record.getRejectionCodes().add("NO_AUDITABLE_CASE");
                    }
                }
            }
            long elapsed = System.currentTimeMillis() - t0;
            CaseAnalysisInvocationLog.thirdPartyComplete(
                    "法规案例检索",
                    elapsed,
                    "mcpCalls=" + mcpCalls
                            + " statutes=" + statutes.size()
                            + " cases=" + cases.size());
            return new RetrievalHits(plan, statuteQ, caseQ, statutes, cases, mcpCalls, elapsed, observe(invocations));
        } catch (Exception e) {
            PkuLawMcpInvocationLog.endBatch();
            List<McpInvocationRecord> invocations = McpInvocationRecorder.fromEvents(PkuLawMcpInvocationLog.drainEvents(), "P04");
            PkuLawMcpInvocationLog.clear();
            CaseAnalysisInvocationLog.thirdPartyFailed("法规案例检索", System.currentTimeMillis() - t0, e);
            log.warn("检索失败：{}", e.getMessage());
            return new RetrievalHits(plan, statuteQ, caseQ, List.of(), List.of(), 0, System.currentTimeMillis() - t0, observe(invocations));
        } finally {
            PkuLawMcpInvocationLog.clear();
        }
    }

    private List<DocumentPanelItem> searchCasesRanked(
            CaseAnalysisSessionDocument doc, String caseQ, RetrievalBudget budget) {
        // 排序和截断统一在 DualPathLegalRagService 内完成，避免同一批命中被重复重排。
        return dualPathLegalRagService.searchCasesDual(caseQ, List.of(), doc, caseQ, budget);
    }

    /**
     * 兼容 Agent 工具：无 session 时仍用原始 query（不推荐）。
     */
    @Tool(description = "检索法规与案例。mode=statute/case/both。法规/案例均优先走北大法宝 MCP；禁止编造未命中内容。")
    public String legalRetrieval(
            @ToolParam(description = "检索查询词，可为案情摘要或争议焦点") String query,
            @ToolParam(description = "检索模式：statute / case / both") String mode) {
        String q = query == null ? "" : query.trim();
        String m = StringUtils.hasText(mode) ? mode.trim().toLowerCase() : "both";
        long t0 = System.currentTimeMillis();
        PkuLawMcpInvocationLog.beginBatch();
        CaseAnalysisInvocationLog.thirdPartyStart(
                "法规案例检索", "query=" + q + " mode=" + m + " note=legacy-query-no-session");
        List<DocumentPanelItem> statutes = new ArrayList<>();
        List<DocumentPanelItem> cases = new ArrayList<>();
        List<String> noExtraIssues = List.of();
        boolean wantStatute = "statute".equals(m) || "both".equals(m);
        boolean wantCase = "case".equals(m) || "both".equals(m);
        try {
            if (wantStatute) {
                statutes = dualPathLegalRagService.searchStatutesDual(q, noExtraIssues);
            }
            if (wantCase) {
                cases = dualPathLegalRagService.searchCasesDual(q, noExtraIssues);
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("statutes", statutes);
            body.put("cases", cases);
            String json = objectMapper.writeValueAsString(body);
            PkuLawMcpInvocationLog.endBatch();
            CaseAnalysisInvocationLog.thirdPartyComplete(
                    "法规案例检索", System.currentTimeMillis() - t0, "preview=" + CaseAnalysisInvocationLog.preview(json));
            return json;
        } catch (Exception e) {
            PkuLawMcpInvocationLog.endBatch();
            return "{\"statutes\":[],\"cases\":[]}";
        }
    }

    private List<McpInvocationRecord> observe(List<McpInvocationRecord> invocations) {
        if (toolInvocationObserver != null) {
            toolInvocationObserver.observe(invocations);
        }
        return invocations;
    }

    public String toJson(RetrievalHits hits) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("statutes", hits.statutes());
            body.put("cases", hits.cases());
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            return "{\"statutes\":[],\"cases\":[]}";
        }
    }

    /** 争议层检索去重键：已冻结计划的法规 + 类案 query。 */
    public String dedupeKey(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute) {
        LegalRetrievalPlan frozen = findFrozenPlan(doc, dispute);
        if (frozen != null) {
            return nullToEmpty(frozen.getStatuteQuery()) + "\u0001" + nullToEmpty(frozen.getCaseQuery());
        }
        return caseQueryComposer.statuteQuery(doc, dispute, null)
                + "\u0001"
                + caseQueryComposer.similarCaseQuery(doc, dispute);
    }

    private static LegalRetrievalPlan findFrozenPlan(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute) {
        if (doc == null || doc.getRetrievalPlans() == null || dispute == null) {
            return null;
        }
        String issueId = dispute.getId();
        for (LegalRetrievalPlan plan : doc.getRetrievalPlans()) {
            if (plan != null && issueId != null && issueId.equals(plan.getIssueId())
                    && org.springframework.util.StringUtils.hasText(plan.getPlanId())) {
                return plan;
            }
        }
        return null;
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }

    public record RetrievalHits(LegalRetrievalPlan plan,
            String statuteQuery, String caseQuery, List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases,
            int mcpCalls, long elapsedMs, List<McpInvocationRecord> invocations) {
        public RetrievalHits {
            if (invocations == null) {
                invocations = List.of();
            }
        }
        public RetrievalHits(LegalRetrievalPlan plan, String statuteQuery, String caseQuery,
                List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases, int mcpCalls, long elapsedMs) {
            this(plan, statuteQuery, caseQuery, statutes, cases, mcpCalls, elapsedMs, List.of());
        }
        public RetrievalHits(LegalRetrievalPlan plan, String statuteQuery, String caseQuery,
                List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases) {
            this(plan, statuteQuery, caseQuery, statutes, cases, 0, 0L, List.of());
        }
        public RetrievalHits(String statuteQuery, String caseQuery, List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases) {
            this(null, statuteQuery, caseQuery, statutes, cases, 0, 0L, List.of());
        }
    }
}
