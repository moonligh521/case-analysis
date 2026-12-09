package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.RevisionLayer;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LawApplyHitFilter;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 案情分析编排共享辅助（载荷拼装、检索回填、下游清理）。
 */
@Component
public class CaseAnalysisSupport {

    public static final String HINT_NO_DATA = "暂无数据";
    public static final String HINT_CASE_REF = "类案参考，非胜诉概率或法官倾向预测";

    /** P02 载荷预算组装器 */
    private final SyncPayloadAssembler syncPayloadAssembler;

    private final CaseQueryComposer caseQueryComposer;
    private final CaseAnalysisSessionRevisionService revisionService;

    /** 注入预算组装器，供 buildSyncPayload 单路径委托 */
    public CaseAnalysisSupport(SyncPayloadAssembler syncPayloadAssembler, CaseQueryComposer caseQueryComposer) {
        this(syncPayloadAssembler, caseQueryComposer, new CaseAnalysisSessionRevisionService());
    }

    @Autowired
    public CaseAnalysisSupport(
            SyncPayloadAssembler syncPayloadAssembler,
            CaseQueryComposer caseQueryComposer,
            CaseAnalysisSessionRevisionService revisionService) {
        this.syncPayloadAssembler = syncPayloadAssembler;
        this.caseQueryComposer = caseQueryComposer;
        this.revisionService = revisionService;
    }

    /** 拼同步载荷（委托预算组装器，避免双路径拼接） */
    public String buildSyncPayload(SyncRunReq req) {
        return syncPayloadAssembler.assemble(req);
    }

    /** 法规双路 primary query（争点摘要 + 案由；不含法院/法官）。 */
    public String buildRagPrimary(CaseAnalysisSessionDocument doc) {
        return caseQueryComposer.statutePrimaryQuery(doc);
    }

    /** 类案双路 primary query（案由 + 争点 + 关键事实）。 */
    public String buildSimilarCasePrimary(CaseAnalysisSessionDocument doc) {
        return caseQueryComposer.similarCaseQuery(doc, null);
    }

    /** 法规双路 issue queries（每争点一条）。 */
    public List<String> buildStatuteIssueQueries(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getDisputes() == null) {
            return List.of();
        }
        return doc.getDisputes().stream()
                .map(d -> caseQueryComposer.statuteQuery(doc, d, null))
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.toList());
    }

    /** 类案双路 issue queries（每争点一条）。 */
    public List<String> buildSimilarCaseIssueQueries(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getDisputes() == null) {
            return List.of();
        }
        return doc.getDisputes().stream()
                .map(d -> caseQueryComposer.similarCaseQuery(doc, d))
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * 法规检索句后缀案由（兼容旧调用；不再追加法院/法官）。
     * @deprecated 请用 {@link CaseQueryComposer#statuteQuery}
     */
    @Deprecated
    public String enrichRetrievalQuery(String query, CaseAnalysisSessionDocument doc) {
        return caseQueryComposer.statuteQuery(doc, null, query);
    }

    /** 法律适用：用检索命中写回案例/法规 */
    public void fillLawApplyFromHits(CaseAnalysisResults results,
                                     List<DocumentPanelItem> statutes,
                                     List<DocumentPanelItem> cases) {
        if (results == null) {
            return;
        }
        CaseAnalysisResults.LawApplyBlock law = results.getLawApply();
        if (law == null) {
            law = new CaseAnalysisResults.LawApplyBlock();
            results.setLawApply(law);
        }
        if (statutes != null && !statutes.isEmpty()) {
            List<Map<String, Object>> statuteMaps = new ArrayList<>();
            // 法律适用只展示已核验具体条文；法规级候选由检索闭环处理，不能冒充依据。
            for (DocumentPanelItem s : LawApplyHitFilter.filterVerifiedStatutes(statutes)) {
                if (s == null) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", s.getName());
                m.put("articleNo", s.getArticleNo());
                m.put("retrievalHitId", s.getRetrievalHitId());
                m.put("content", s.getContent());
                m.put("effectiveness", s.getEffectiveness());
                String eff = s.getEffectiveness() == null ? "" : s.getEffectiveness().trim();
                if (StringUtils.hasText(eff)) {
                    m.put("currentNote", "效力状态：" + eff);
                } else {
                    m.put("currentNote", "效力状态：以检索快照为准，请人工核验");
                }
                m.put(
                        "behaviorTimeNote",
                        Boolean.TRUE.equals(s.getHistoricalCandidate())
                                ? "该条为历史行为案件的无时效过滤补检候选；请按签约/履约日期核验当时有效版本，未核验前不得直接援引。"
                                : "行为发生时适用版本请结合签约/履约时间核验；展示法规为检索命中文本，未必等于行为时有效文本");
                statuteMaps.add(m);
            }
            if (!statuteMaps.isEmpty()) {
                law.setStatutes(statuteMaps);
                law.setEmptyHint(null);
            }
        }
        if (cases != null && !cases.isEmpty()) {
            List<Map<String, Object>> caseMaps = new ArrayList<>();
            for (DocumentPanelItem c : LawApplyHitFilter.filterCases(cases)) {
                if (c != null) {
                    caseMaps.add(toCaseHit(c));
                }
            }
            if (!caseMaps.isEmpty()) {
                law.setCases(caseMaps);
                law.setEmptyHint(null);
            }
        }
    }

    /** 裁判预测：类案以检索命中为准；无命中则暂无数据，禁止胜诉概率口径 */
    public void fillJudgmentSimilarCases(CaseAnalysisResults results, List<DocumentPanelItem> cases) {
        if (results == null) {
            return;
        }
        CaseAnalysisResults.JudgmentBlock judgment = results.getJudgment();
        if (judgment == null) {
            judgment = new CaseAnalysisResults.JudgmentBlock();
            results.setJudgment(judgment);
        }
        judgment.setSupportingFactors(CaseAnalysisCitationGate.stripWinRateList(judgment.getSupportingFactors()));
        judgment.setUnfavorableFactors(CaseAnalysisCitationGate.stripWinRateList(judgment.getUnfavorableFactors()));
        List<Map<String, Object>> similar = new ArrayList<>();
        List<DocumentPanelItem> filtered = LawApplyHitFilter.filterCases(cases);
        for (DocumentPanelItem c : filtered) {
            if (c != null) {
                similar.add(toCaseHit(c));
            }
        }
        judgment.setSimilarCases(similar);
        // 律师 5.2 样本披露
        judgment.setSampleCount(similar.size());
        if (similar.isEmpty()) {
            judgment.setNote("暂无统计样本，仅列检索命中类案参考；禁止输出胜诉概率或法官倾向。");
            judgment.setSampleScope("无");
            judgment.setFilterCriteria("本次双路径检索无有效类案命中");
            judgment.setDataGaps("类案样本不足，不得据此预测裁判结果");
            judgment.setSupportingFactors(new ArrayList<>());
            judgment.setUnfavorableFactors(new ArrayList<>());
        } else {
            judgment.setNote(HINT_CASE_REF + "；样本数=" + similar.size() + "（检索命中，非全库统计）");
            judgment.setSampleScope("以本次检索命中类案为样本，地域/审级随命中结果而定");
            judgment.setFilterCriteria("双路径检索 + 效力过滤后的类案列表");
            judgment.setDataGaps("非全库抽样；未覆盖全部法院与全部年份");
            // 有类案时禁止利弊因素空壳
            if (judgment.getSupportingFactors() == null || judgment.getSupportingFactors().isEmpty()) {
                judgment.setSupportingFactors(new ArrayList<>(List.of(
                        "类案样本显示验收/实际使用后法院可能支持到期价款（参考，非胜诉率）")));
            }
            if (judgment.getUnfavorableFactors() == null || judgment.getUnfavorableFactors().isEmpty()) {
                judgment.setUnfavorableFactors(new ArrayList<>(List.of(
                        "类案样本亦存在因验收材料缺失而不支持逾期违约金等情形（参考）")));
            }
        }
    }

    /** 清下游 */
    public void clearDownstream(CaseAnalysisSessionDocument doc, CaseAnalysisStepEnum fromStep) {
        if (doc == null || fromStep == null) {
            return;
        }
        switch (fromStep) {
            case SYNC -> {
                revisionService.advance(doc, RevisionLayer.INPUT);
                doc.setOrganize(null);
                doc.setKnowledgeGraph(null);
                doc.setDisputes(null);
                doc.setKnowledgeGraph(null);
                clearResultsState(doc);
                doc.setOrganizeRev(null);
                doc.setDisputeRev(null);
                doc.setStatuteHits(new java.util.ArrayList<>());
                doc.setCaseHits(new java.util.ArrayList<>());
                doc.setJudgmentCaseHits(new java.util.ArrayList<>());
                doc.setRetrievalPlans(new java.util.ArrayList<>());
                doc.setRetrievalClosures(new java.util.ArrayList<>());
                doc.setStatuteResolutionTasks(new java.util.ArrayList<>());
                doc.setRecoveryRecords(new java.util.ArrayList<>());
                clearCanonicalIssueState(doc);
                clearResearchExecutionCache(doc);
            }
            case ORGANIZE -> {
                revisionService.advance(doc, RevisionLayer.FACT);
                doc.setDisputes(null);
                clearResultsState(doc);
                long orgRev = doc.getOrganizeRev() == null ? 0L : doc.getOrganizeRev();
                doc.setOrganizeRev(orgRev + 1);
                doc.setDisputeRev(null);
                doc.setStatuteHits(new java.util.ArrayList<>());
                doc.setCaseHits(new java.util.ArrayList<>());
                doc.setJudgmentCaseHits(new java.util.ArrayList<>());
                doc.setRetrievalPlans(new java.util.ArrayList<>());
                doc.setRetrievalClosures(new java.util.ArrayList<>());
                doc.setStatuteResolutionTasks(new java.util.ArrayList<>());
                doc.setRecoveryRecords(new java.util.ArrayList<>());
                clearCanonicalIssueState(doc);
                clearResearchExecutionCache(doc);
            }
            case DISPUTE -> {
                revisionService.advance(doc, RevisionLayer.ISSUE);
                clearResultsState(doc);
                clearCanonicalIssueState(doc);
                long dRev = doc.getDisputeRev() == null ? 0L : doc.getDisputeRev();
                doc.setDisputeRev(dRev + 1);
                doc.setJudgmentCaseHits(new java.util.ArrayList<>());
            }
            case RESULT -> {
                // 无下游
            }
        }
    }

    /** 单条争点重生成只使已发布成果过期，不删除不可变发布版本。 */
    public void invalidateAfterDisputeRegen(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return;
        }
        revisionService.advance(doc, RevisionLayer.ISSUE);
        long disputeRevision = doc.getDisputeRev() == null ? 0L : doc.getDisputeRev();
        doc.setDisputeRev(disputeRevision + 1);
        doc.setPendingResults(null);
        doc.setPendingResultsMeta(new java.util.LinkedHashMap<>());
        doc.setPendingResultVersion(null);
        doc.setResultsPromoteMessage(null);
        doc.setJudgmentCaseHits(new java.util.ArrayList<>());
        doc.setEvidenceMatrix(new java.util.ArrayList<>());
        doc.setResultProjectionRevision(null);
        doc.setResultProjectionFailures(new java.util.LinkedHashMap<>());
        doc.setResultProjectionCompletedTabs(new java.util.LinkedHashSet<>());
    }

    /** 人工事实写入推进事实层 revision，供 nextStep 乐观锁与重放键使用。 */
    public void advanceFactRevision(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return;
        }
        if (doc.getResults() != null && !resultsStale(doc)) {
            long organizeRevision = doc.getOrganizeRev() == null ? 0L : doc.getOrganizeRev();
            doc.setOrganizeRev(organizeRevision + 1);
        }
        revisionService.advance(doc, RevisionLayer.FACT);
        clearResearchExecutionCache(doc);
    }

    private static void clearResultsState(CaseAnalysisSessionDocument doc) {
        doc.setResults(null);
        doc.setGuard(null);
        doc.setResultVersion(null);
        doc.setResultsMeta(new java.util.LinkedHashMap<>());
        doc.setPreviousResults(null);
        doc.setPendingResults(null);
        doc.setPendingResultsMeta(new java.util.LinkedHashMap<>());
        doc.setPendingResultVersion(null);
        doc.setResultsPromoteMessage(null);
        doc.setResultsOrganizeRev(null);
        doc.setResultsDisputeRev(null);
        doc.setRetrievalRunId(null);
        doc.setEvidenceMatrix(new java.util.ArrayList<>());
        doc.setResultProjectionRevision(null);
        doc.setResultProjectionFailures(new java.util.LinkedHashMap<>());
        doc.setResultProjectionCompletedTabs(new java.util.LinkedHashSet<>());
    }

    private static void clearCanonicalIssueState(CaseAnalysisSessionDocument doc) {
        doc.setAnalysisIssues(new java.util.ArrayList<>());
        doc.setResearchQuestions(new java.util.ArrayList<>());
        doc.setAuthorityRefs(new java.util.ArrayList<>());
        doc.setIssueConclusions(new java.util.ArrayList<>());
        doc.setEvidenceMatrix(new java.util.ArrayList<>());
        doc.setResultProjectionRevision(null);
        doc.setResultProjectionFailures(new java.util.LinkedHashMap<>());
        doc.setResultProjectionCompletedTabs(new java.util.LinkedHashSet<>());
    }

    private static void clearResearchExecutionCache(CaseAnalysisSessionDocument doc) {
        doc.setResearchExecutionCache(new java.util.LinkedHashMap<>());
        doc.setResearchExecutionMeta(new java.util.LinkedHashMap<>());
    }

    /** 成果落库时绑定版本戳 */
    public void bindResultsRevs(CaseAnalysisSessionDocument doc, String retrievalRunId) {
        if (doc == null) {
            return;
        }
        doc.setResultsOrganizeRev(doc.getOrganizeRev());
        doc.setResultsDisputeRev(doc.getDisputeRev());
        doc.setRetrievalRunId(retrievalRunId);
    }

    /** 成果是否相对最新梳理/焦点过期 */
    public boolean resultsStale(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getResults() == null) {
            return false;
        }
        Long o = doc.getOrganizeRev();
        Long d = doc.getDisputeRev();
        Long ro = doc.getResultsOrganizeRev();
        Long rd = doc.getResultsDisputeRev();
        if (o != null && (ro == null || !o.equals(ro))) {
            return true;
        }
        if (d != null && (rd == null || !d.equals(rd))) {
            return true;
        }
        return false;
    }

    private static Map<String, Object> toCaseHit(DocumentPanelItem c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", c.getTitle());
        m.put("caseNo", c.getCaseNo());
        m.put("retrievalHitId", c.getRetrievalHitId());
        m.put("court", c.getCourt());
        m.put("date", c.getDecisionDate());
        m.put("docType", c.getDocType());
        m.put("opinion", c.getCourtOpinion());
        m.put("result", c.getJudgmentResult());
        m.put("summary", c.getSummary());
        m.put("url", c.getUrl());
        return m;
    }

    /** 刷新标题 */
    public void refreshTitle(CaseAnalysisSessionDocument doc, String summary) {
        if (!StringUtils.hasText(summary)) {
            return;
        }
        String title = summary.trim();
        if (title.length() > 40) {
            title = title.substring(0, 40) + "…";
        }
        doc.setTitle(title);
    }
}
