package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabRevision;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.TabExecutionResult;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ExtendFallback;
import com.moonligh.caseanalysis.service.caseanalysis.quality.MinimumDeliverableGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.GuardSeverityParser;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 成果版本晋升：首次写入 results，重分析 staging 到 pending*，终态后 PROMOTE 或 KEEP_OLD。
 */
public final class CaseAnalysisResultVersionSupport {

    public static final String STATUS_GENERATING = "GENERATING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_NO_DATA = "NO_DATA";
    public static final String STATUS_BLOCKED = "BLOCKED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_FAILED_TECHNICAL = "FAILED_TECHNICAL";
    public static final String STATUS_SUPERSEDED = "SUPERSEDED";

    public static final String BUSINESS_NORMAL = "NORMAL";
    public static final String BUSINESS_NO_DATA = "NO_DATA";
    public static final String BUSINESS_DEGRADED = "DEGRADED";
    public static final String BUSINESS_BLOCKED_EVIDENCE_GAP = "BLOCKED_EVIDENCE_GAP";

    public static final List<String> TAB_KEYS = List.of("judgment", "lawApply", "opinion", "evidence", "extend");
    public static final Set<String> NO_DATA_TABS = Set.of("judgment", "lawApply");

    public static final String KEEP_OLD_MESSAGE = "新版本生成失败，已保留上一版";

    private static final ObjectMapper COPY_MAPPER = new ObjectMapper().findAndRegisterModules();
    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public enum PromoteDecision {
        PROMOTE,
        KEEP_OLD,
        WAIT
    }

    private CaseAnalysisResultVersionSupport() {}

    /**
     * 是否存在已成功发布的成果：results 非空且 resultsMeta 中至少一个 Tab 为 COMPLETED 或 NO_DATA。
     * 首次运行失败时 results 可能已创建但 meta 全为 FAILED/GENERATING，不应视为已发布。
     */
    public static boolean hasPublishedResults(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getResults() == null) {
            return false;
        }
        Map<String, ResultTabMeta> meta = doc.getResultsMeta();
        if (meta == null || meta.isEmpty()) {
            return false;
        }
        for (ResultTabMeta tab : meta.values()) {
            if (tab == null || !StringUtils.hasText(tab.getStatus())) {
                continue;
            }
            String status = tab.getStatus();
            if (STATUS_COMPLETED.equals(status) || STATUS_NO_DATA.equals(status) || STATUS_BLOCKED.equals(status)) {
                return true;
            }
        }
        return false;
    }

    /** 五 Tab 均为终态且无一 FAILED（允许 judgment/lawApply 为 NO_DATA）时可晋升。 */
    public static boolean isPromotable(Map<String, ResultTabMeta> meta) {
        if (meta == null || meta.isEmpty()) {
            return false;
        }
        for (String key : TAB_KEYS) {
            ResultTabMeta tab = meta.get(key);
            if (tab == null || !StringUtils.hasText(tab.getStatus())) {
                return false;
            }
            String status = tab.getStatus();
            if (STATUS_GENERATING.equals(status)
                    || STATUS_FAILED.equals(status)
                    || STATUS_FAILED_TECHNICAL.equals(status)) {
                return false;
            }
            if (STATUS_NO_DATA.equals(status) && !NO_DATA_TABS.contains(key)) {
                return false;
            }
        }
        return true;
    }

    /** 全量重分析：保留当前 results 可见，staging 写入 pending*。 */
    public static void beginPending(CaseAnalysisSessionDocument doc) {
        int current = doc.getResultVersion() == null ? 0 : doc.getResultVersion();
        doc.setPendingResultVersion(current + 1);
        doc.setPendingResults(copyResults(doc.getResults()));
        doc.setPendingResultsMeta(allGenerating());
        doc.setResultsPromoteMessage(null);
    }

    /** 首次全量生成：resultVersion=1，五 Tab GENERATING。 */
    public static void beginFirstRun(CaseAnalysisSessionDocument doc) {
        doc.setResultVersion(1);
        if (doc.getResults() == null) {
            doc.setResults(new CaseAnalysisResults());
        }
        doc.setResultsMeta(allGenerating());
        doc.setResultsPromoteMessage(null);
    }

    /** 单 Tab 重跑：仅该 Tab staging 为 GENERATING。 */
    public static void beginSingleTabPending(CaseAnalysisSessionDocument doc, String tabKey) {
        doc.setPendingResults(copyResults(doc.getResults()));
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        ResultTabMeta m = new ResultTabMeta();
        m.setStatus(STATUS_GENERATING);
        meta.put(tabKey, m);
        doc.setPendingResultsMeta(meta);
        doc.setResultsPromoteMessage(null);
    }

    /** 重分析结束后：PROMOTE 切换 pending→current，或 KEEP_OLD 丢弃 pending。 */
    public static PromoteDecision evaluateAndApply(CaseAnalysisSessionDocument doc) {
        if (doc.getPendingResultVersion() == null) {
            if (!allTerminal(doc.getResultsMeta())) {
                return PromoteDecision.WAIT;
            }
            doc.setResultsPromoteMessage(null);
            return PromoteDecision.PROMOTE;
        }
        Map<String, ResultTabMeta> pendingMeta = doc.getPendingResultsMeta();
        if (!allTerminal(pendingMeta)) {
            return PromoteDecision.WAIT;
        }
        if (isPromotable(pendingMeta)) {
            doc.setPreviousResults(copyResults(doc.getResults()));
            doc.setResults(copyResults(doc.getPendingResults()));
            doc.setResultsMeta(copyMetaMap(doc.getPendingResultsMeta()));
            doc.setResultVersion(doc.getPendingResultVersion());
            clearPending(doc);
            doc.setResultsPromoteMessage(null);
            return PromoteDecision.PROMOTE;
        }
        clearPending(doc);
        doc.setResultsPromoteMessage(KEEP_OLD_MESSAGE);
        return PromoteDecision.KEEP_OLD;
    }

    /** P11-only re-audit creates a new version while retaining the prior published payload. */
    public static void promoteAuditOnlyVersion(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getResults() == null) return;
        CaseAnalysisResults prior = copyResults(doc.getResults());
        doc.setPreviousResults(prior);
        doc.setResults(copyResults(doc.getResults()));
        doc.setResultVersion((doc.getResultVersion() == null ? 0 : doc.getResultVersion()) + 1);
    }

    /** 单 Tab 重跑结束后：成功替换该 Tab，失败保留旧 Tab。 */
    public static PromoteDecision applySingleTab(CaseAnalysisSessionDocument doc, String tabKey) {
        Map<String, ResultTabMeta> pendingMeta = doc.getPendingResultsMeta();
        if (pendingMeta == null) {
            return PromoteDecision.WAIT;
        }
        ResultTabMeta tab = pendingMeta.get(tabKey);
        if (tab == null || STATUS_GENERATING.equals(tab.getStatus())) {
            return PromoteDecision.WAIT;
        }
        if (STATUS_FAILED.equals(tab.getStatus()) || STATUS_FAILED_TECHNICAL.equals(tab.getStatus())) {
            clearSingleTabPending(doc);
            return PromoteDecision.KEEP_OLD;
        }
        if (doc.getResults() == null) {
            doc.setResults(new CaseAnalysisResults());
        }
        mergeTab(doc.getPendingResults(), doc.getResults(), tabKey);
        if (doc.getResultsMeta() == null) {
            doc.setResultsMeta(new LinkedHashMap<>());
        }
        doc.getResultsMeta().put(tabKey, copyMetaEntry(tab));
        clearSingleTabPending(doc);
        doc.setResultsPromoteMessage(null);
        return PromoteDecision.PROMOTE;
    }

    /** 根据检索空态与 per-tab 失败信息写终态 meta。 */
    public static void finalizeTabMeta(
            Map<String, ResultTabMeta> meta,
            boolean noJudgmentData,
            boolean noLawApplyData,
            Map<String, String> tabFailures,
            Integer regenTabCode) {
        finalizeTabMeta(meta, noJudgmentData, noLawApplyData, tabFailures, regenTabCode, null, null);
    }

    /** 结合 Tab 执行结果与成果快照，避免“有内容却标 FAILED_TECHNICAL”。 */
    public static void finalizeTabMeta(
            Map<String, ResultTabMeta> meta,
            boolean noJudgmentData,
            boolean noLawApplyData,
            Map<String, String> tabFailures,
            Integer regenTabCode,
            Map<String, TabExecutionResult> tabExecutions,
            CaseAnalysisResults results) {
        if (meta == null) {
            return;
        }
        List<String> keys = regenTabCode == null
                ? TAB_KEYS
                : List.of(metaKey(CaseAnalysisResultTabEnum.getByCode(regenTabCode)));
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            ResultTabMeta m = meta.computeIfAbsent(key, k -> new ResultTabMeta());
            TabExecutionResult exec = tabExecutions == null ? null : tabExecutions.get(key);
            boolean judgmentEmpty = noJudgmentData && !hasProjectedJudgment(results);
            boolean lawEmpty = noLawApplyData && !hasProjectedLawApply(results);
            if (tabFailures != null && tabFailures.containsKey(key)) {
                String mapped = exec == null ? TabExecutionResult.TECHNICAL_FAILURE
                        : com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.mapFromFallback(
                                exec.outcome(), exec.failurePhase());
                if (TabExecutionResult.FALLBACK_OK.equals(exec == null ? null : exec.outcome())
                        || TabExecutionResult.RULE_BASED_OK.equals(mapped)
                        || TabExecutionResult.DEGRADED.equals(exec == null ? null : exec.outcome())) {
                    m.setStatus(STATUS_COMPLETED);
                    boolean degraded = isDegradedExecution(exec, mapped);
                    m.setOutcome(degraded ? TabExecutionResult.DEGRADED : mapped);
                    m.setBusinessStatus(degraded ? BUSINESS_DEGRADED : BUSINESS_NORMAL);
                    m.setErrorMessage(tabFailures.get(key));
                    m.setGeneratedAt(TS.format(LocalDateTime.now()));
                } else {
                    m.setStatus(STATUS_FAILED_TECHNICAL);
                    m.setOutcome(TabExecutionResult.TECHNICAL_FAILURE);
                    m.setBusinessStatus(BUSINESS_BLOCKED_EVIDENCE_GAP);
                    m.setErrorMessage(tabFailures.get(key));
                }
                continue;
            }
            if (exec != null && StringUtils.hasText(exec.outcome())) {
                String mapped = com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.mapFromFallback(
                        exec.outcome(), exec.failurePhase());
                boolean degraded = isDegradedExecution(exec, mapped);
                m.setOutcome(degraded ? TabExecutionResult.DEGRADED : mapped);
                m.setBusinessStatus(degraded ? BUSINESS_DEGRADED : BUSINESS_NORMAL);
            }
            if ("judgment".equals(key) && judgmentEmpty) {
                m.setStatus(STATUS_NO_DATA);
                m.setBusinessStatus(BUSINESS_NO_DATA);
                m.setNoDataReason(CaseAnalysisSupport.HINT_NO_DATA);
                continue;
            }
            if ("lawApply".equals(key) && lawEmpty) {
                m.setStatus(STATUS_NO_DATA);
                m.setBusinessStatus(BUSINESS_NO_DATA);
                m.setNoDataReason(CaseAnalysisSupport.HINT_NO_DATA);
                continue;
            }
            m.setStatus(STATUS_COMPLETED);
            if (!StringUtils.hasText(m.getBusinessStatus())) {
                m.setBusinessStatus(BUSINESS_NORMAL);
            }
            m.setGeneratedAt(TS.format(LocalDateTime.now()));
        }
    }

    private static boolean isDegradedExecution(TabExecutionResult exec, String mappedOutcome) {
        if (exec == null) {
            return false;
        }
        if (TabExecutionResult.DEGRADED.equals(exec.outcome())) {
            return true;
        }
        String phase = exec.failurePhase() == null ? "" : exec.failurePhase().toUpperCase();
        return TabExecutionResult.RULE_BASED_OK.equals(mappedOutcome)
                && (phase.contains("EMPTY")
                        || phase.contains("TIMEOUT")
                        || phase.contains("PAYMENT")
                        || "MODEL_EMPTY_RESPONSE".equals(phase)
                        || "MODEL_TIMEOUT".equals(phase));
    }

    static boolean hasProjectedJudgment(CaseAnalysisResults results) {
        if (results == null || results.getJudgment() == null) {
            return false;
        }
        CaseAnalysisResults.JudgmentBlock judgment = results.getJudgment();
        return notEmpty(judgment.getConclusionScopes())
                || notEmpty(judgment.getSupportingFactors())
                || notEmpty(judgment.getUnfavorableFactors());
    }

    static boolean hasProjectedLawApply(CaseAnalysisResults results) {
        if (results == null || results.getLawApply() == null) {
            return false;
        }
        CaseAnalysisResults.LawApplyBlock law = results.getLawApply();
        return notEmpty(law.getStatutes()) || notEmpty(law.getCases());
    }

    private static boolean notEmpty(List<?> values) {
        return values != null && !values.isEmpty();
    }

    /** 将 P11 BLOCK 投影到成果 Tab meta，区分内容阻断与技术失败。 */
    public static void applyGuardTabOutcomes(Map<String, ResultTabMeta> meta, CaseGuardResult guard) {
        if (meta == null || guard == null) {
            return;
        }
        if ("BLOCKED".equals(guard.getStatus())) {
            Set<String> blocked = blockedTabKeys(guard);
            if (blocked.isEmpty()) {
                blocked = new LinkedHashSet<>(TAB_KEYS);
            }
            for (String key : blocked) {
                ResultTabMeta tab = meta.get(key);
                if (tab == null) {
                    continue;
                }
                if (STATUS_FAILED_TECHNICAL.equals(tab.getStatus()) || STATUS_FAILED.equals(tab.getStatus())) {
                    continue;
                }
                tab.setStatus(STATUS_BLOCKED);
                tab.setValidateStatus("BLOCKED");
                tab.setOutcome("BLOCKED");
            }
        }
        applyPendingVerifyTabOutcomes(meta, guard);
    }

    /** 主体名称待核等 WARN：在证据 Tab 显式标 PENDING_VERIFY，不改 COMPLETED。 */
    public static void applyPendingVerifyTabOutcomes(Map<String, ResultTabMeta> meta, CaseGuardResult guard) {
        if (meta == null || guard == null || guard.getIssueItems() == null) {
            return;
        }
        boolean pendingParty = false;
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue != null && "PARTY_NAME_PENDING_VERIFY".equals(issue.getCode())) {
                pendingParty = true;
                break;
            }
        }
        if (!pendingParty) {
            return;
        }
        ResultTabMeta evidence = meta.get("evidence");
        if (evidence == null) {
            return;
        }
        if (STATUS_FAILED_TECHNICAL.equals(evidence.getStatus())
                || STATUS_FAILED.equals(evidence.getStatus())
                || STATUS_BLOCKED.equals(evidence.getStatus())) {
            return;
        }
        evidence.setValidateStatus("PENDING_VERIFY");
    }

    /** revision 投影：将 Tab meta 终态同步到 outcome/revisionId。 */
    public static void projectTabRevisions(Map<String, ResultTabMeta> meta, String retrievalRunId, int resultVersion) {
        if (meta == null) {
            return;
        }
        String revPrefix = (retrievalRunId == null ? "legacy" : retrievalRunId) + ":v" + resultVersion;
        for (Map.Entry<String, ResultTabMeta> e : meta.entrySet()) {
            if (e.getValue() == null) {
                continue;
            }
            ResultTabMeta tab = e.getValue();
            tab.setRevisionId(revPrefix + ":" + e.getKey());
            if (!StringUtils.hasText(tab.getOutcome())) {
                tab.setOutcome(outcomeOf(tab.getStatus()));
            }
        }
    }

    /** 写入完整 ResultTabRevision（raw=guard 前快照，sanitized=净化后）。 */
    @SuppressWarnings("unchecked")
    public static void persistTabRevisions(
            CaseAnalysisSessionDocument doc,
            CaseAnalysisResults raw,
            CaseAnalysisResults sanitized,
            Map<String, ResultTabMeta> meta,
            CaseGuardResult guard,
            String retrievalRunId,
            int resultVersion) {
        if (doc == null || meta == null) {
            return;
        }
        if (doc.getResultTabRevisions() == null) {
            doc.setResultTabRevisions(new LinkedHashMap<>());
        }
        String revPrefix = (retrievalRunId == null ? "legacy" : retrievalRunId) + ":v" + resultVersion;
        String now = TS.format(LocalDateTime.now());
        for (String key : TAB_KEYS) {
            ResultTabMeta tabMeta = meta.get(key);
            if (tabMeta == null) {
                continue;
            }
            ResultTabRevision rev = new ResultTabRevision();
            rev.setRevisionId(revPrefix + ":" + key);
            rev.setSessionId(doc.getSessionId());
            rev.setTab(key);
            rev.setAttempt(resultVersion);
            rev.setGeneratedAt(now);
            rev.setRetrievalRunId(retrievalRunId);
            rev.setOutcome(StringUtils.hasText(tabMeta.getOutcome()) ? tabMeta.getOutcome() : outcomeOf(tabMeta.getStatus()));
            try {
                Object rawBlock = blockOf(raw, key);
                Object sanitizedBlock = blockOf(sanitized, key);
                rev.setRawPayload(rawBlock == null ? Map.of() : COPY_MAPPER.convertValue(rawBlock, Map.class));
                rev.setNormalizedPayload(rev.getRawPayload());
                rev.setSanitizedPayload(sanitizedBlock == null ? Map.of() : COPY_MAPPER.convertValue(sanitizedBlock, Map.class));
                rev.setSourceIds(extractSourceIds(sanitizedBlock));
            } catch (Exception ignored) {
                rev.setRawPayload(Map.of());
                rev.setNormalizedPayload(Map.of());
                rev.setSanitizedPayload(Map.of());
            }
            if (guard != null && guard.getIssueItems() != null) {
                for (CaseGuardIssue issue : guard.getIssueItems()) {
                    if (issue == null || !"BLOCK".equals(GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage()))) {
                        continue;
                    }
                    String tabKey = moduleToTabKey(issue.getModule());
                    if (key.equals(tabKey) || tabKey == null) {
                        rev.getViolations().add(Map.of(
                                "code", issue.getCode() == null ? "" : issue.getCode(),
                                "message", issue.getMessage() == null ? "" : issue.getMessage()));
                    }
                }
            }
            doc.getResultTabRevisions().put(key, rev);
        }
    }

    private static Object blockOf(CaseAnalysisResults results, String key) {
        if (results == null) {
            return null;
        }
        return switch (key) {
            case "judgment" -> results.getJudgment();
            case "lawApply" -> results.getLawApply();
            case "opinion" -> results.getOpinion();
            case "evidence" -> results.getEvidence();
            case "extend" -> results.getExtend();
            default -> null;
        };
    }

    private static List<String> extractSourceIds(Object block) {
        if (block instanceof CaseAnalysisResults.JudgmentBlock j) {
            return j.getSourceIds() == null ? List.of() : List.copyOf(j.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.LawApplyBlock l) {
            return l.getSourceIds() == null ? List.of() : List.copyOf(l.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.OpinionBlock o) {
            return o.getSourceIds() == null ? List.of() : List.copyOf(o.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.EvidenceBlock e) {
            return e.getSourceIds() == null ? List.of() : List.copyOf(e.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.ExtendBlock x) {
            return x.getSourceIds() == null ? List.of() : List.copyOf(x.getSourceIds());
        }
        return List.of();
    }

    private static String outcomeOf(String status) {
        if (STATUS_BLOCKED.equals(status)) {
            return "BLOCKED";
        }
        if (STATUS_FAILED_TECHNICAL.equals(status) || STATUS_FAILED.equals(status)) {
            return "FAILED_TECHNICAL";
        }
        if (STATUS_COMPLETED.equals(status) || STATUS_NO_DATA.equals(status)) {
            return "SUCCEEDED";
        }
        return status;
    }

    private static Set<String> blockedTabKeys(CaseGuardResult guard) {
        Set<String> keys = new LinkedHashSet<>();
        if (guard.getIssueItems() == null) {
            return keys;
        }
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue == null || !"BLOCK".equals(GuardSeverityParser.resolve(issue.getSeverity(), issue.getMessage()))) {
                continue;
            }
            String code = issue.getCode() == null ? "" : issue.getCode();
            if ("ATTACHMENT_FACT_LOST".equals(code) || "FACT_COMPLETENESS_MISSING".equals(code)
                    || code.startsWith("P03_PAYMENT_PHASE") || code.contains("PAYMENT_PHASE")) {
                keys.addAll(TAB_KEYS);
                continue;
            }
            String key = moduleToTabKey(issue.getModule());
            if (key != null) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static String moduleToTabKey(String module) {
        if (module == null) {
            return null;
        }
        return switch (module) {
            case "judgment" -> "judgment";
            case "lawApply", "law" -> "lawApply";
            case "opinion" -> "opinion";
            case "evidence" -> "evidence";
            case "extend" -> "extend";
            default -> null;
        };
    }

    public static String metaKey(CaseAnalysisResultTabEnum tab) {
        if (tab == null) {
            return null;
        }
        if (tab == CaseAnalysisResultTabEnum.LAW) {
            return "lawApply";
        }
        return tab.getTab();
    }

    public static CaseAnalysisResults copyResults(CaseAnalysisResults src) {
        if (src == null) {
            return new CaseAnalysisResults();
        }
        try {
            return COPY_MAPPER.readValue(COPY_MAPPER.writeValueAsString(src), CaseAnalysisResults.class);
        } catch (Exception e) {
            String detail = e.getClass().getSimpleName()
                    + (e.getMessage() == null || e.getMessage().isBlank() ? "" : (": " + e.getMessage()));
            throw new IllegalStateException("复制成果快照失败: " + detail, e);
        }
    }

    private static Map<String, ResultTabMeta> allGenerating() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : TAB_KEYS) {
            ResultTabMeta m = new ResultTabMeta();
            m.setStatus(STATUS_GENERATING);
            meta.put(key, m);
        }
        return meta;
    }

    private static boolean allTerminal(Map<String, ResultTabMeta> meta) {
        if (meta == null || meta.isEmpty()) {
            return false;
        }
        List<String> keys = meta.size() == 1 ? List.copyOf(meta.keySet()) : TAB_KEYS;
        for (String key : keys) {
            ResultTabMeta tab = meta.get(key);
            if (tab == null || !StringUtils.hasText(tab.getStatus())) {
                return false;
            }
            if (STATUS_GENERATING.equals(tab.getStatus())) {
                return false;
            }
        }
        return true;
    }

    private static void clearPending(CaseAnalysisSessionDocument doc) {
        doc.setPendingResults(null);
        doc.setPendingResultsMeta(new LinkedHashMap<>());
        doc.setPendingResultVersion(null);
    }

    private static void clearSingleTabPending(CaseAnalysisSessionDocument doc) {
        doc.setPendingResults(null);
        doc.setPendingResultsMeta(new LinkedHashMap<>());
    }

    private static Map<String, ResultTabMeta> copyMetaMap(Map<String, ResultTabMeta> src) {
        Map<String, ResultTabMeta> out = new LinkedHashMap<>();
        if (src == null) {
            return out;
        }
        for (Map.Entry<String, ResultTabMeta> e : src.entrySet()) {
            out.put(e.getKey(), copyMetaEntry(e.getValue()));
        }
        return out;
    }

    private static ResultTabMeta copyMetaEntry(ResultTabMeta src) {
        if (src == null) {
            return null;
        }
        ResultTabMeta m = new ResultTabMeta();
        m.setStatus(src.getStatus());
        m.setOutcome(src.getOutcome());
        m.setRevisionId(src.getRevisionId());
        m.setValidateStatus(src.getValidateStatus());
        m.setErrorMessage(src.getErrorMessage());
        m.setNoDataReason(src.getNoDataReason());
        m.setGeneratedAt(src.getGeneratedAt());
        return m;
    }

    private static void mergeTab(CaseAnalysisResults from, CaseAnalysisResults to, String tabKey) {
        if (from == null || to == null || tabKey == null) {
            return;
        }
        switch (tabKey) {
            case "judgment" -> to.setJudgment(from.getJudgment());
            case "lawApply" -> to.setLawApply(from.getLawApply());
            case "opinion" -> to.setOpinion(from.getOpinion());
            case "evidence" -> to.setEvidence(from.getEvidence());
            case "extend" -> to.setExtend(from.getExtend());
            default -> {}
        }
    }

    public static boolean hasTabPayload(CaseAnalysisResults results, String tabKey) {
        if (results == null || tabKey == null) {
            return false;
        }
        return switch (tabKey) {
            case "judgment" -> results.getJudgment() != null
                    && (results.getJudgment().getSimilarCases() != null
                            || StringUtils.hasText(results.getJudgment().getNote()));
            case "lawApply" -> results.getLawApply() != null
                    && (!(results.getLawApply().getStatutes() == null || results.getLawApply().getStatutes().isEmpty())
                            || !(results.getLawApply().getCases() == null || results.getLawApply().getCases().isEmpty())
                            || StringUtils.hasText(results.getLawApply().getEmptyHint()));
            case "opinion" -> results.getOpinion() != null
                    && !MinimumDeliverableGate.isOpinionShell(results.getOpinion(), null);
            case "evidence" -> results.getEvidence() != null
                    && (!(results.getEvidence().getExisting() == null || results.getEvidence().getExisting().isEmpty())
                            || !(results.getEvidence().getToCollect() == null || results.getEvidence().getToCollect().isEmpty()));
            case "extend" -> results.getExtend() != null && !ExtendFallback.isExtendShell(results.getExtend());
            default -> false;
        };
    }
}
