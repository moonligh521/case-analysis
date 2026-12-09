package com.moonligh.caseanalysis.service.caseanalysis.research;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchExecutionCacheEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Executes every ResearchQuestion independently and in normative-then-case order. */
@Component
public class ResearchExecutionService {
    static final int DEFAULT_MAX_ONLINE_MCP_CALLS = 64;
    static final int MAX_CACHE_ENTRIES = 64;
    static final int MAX_TEXT_CHARS = 1200;
    static final int MAX_CACHE_TEXT_CHARS = 200_000;

    public record Batch(
            List<ResearchQuestion> questions,
            List<AuthorityRef> verifiedRefs,
            List<AuthorityRef> auditRefs) {}

    private final ResearchExecutionPort port;
    private final AuthorityRefVerifier verifier;
    private final ResearchExecutionProperties properties;
    private final ConcurrentHashMap<String, CompletableFuture<ResearchExecutionPort.SearchResult>> inFlight =
            new ConcurrentHashMap<>();

    private static final class QuestionExecution {
        private final ResearchQuestion question;
        private final String key;
        private ResearchExecutionPort.SearchResult normative;
        private ResearchExecutionPort.SearchResult cases;
        private boolean normativeCached;
        private boolean caseCached;
        private String skipReason;

        private QuestionExecution(ResearchQuestion question, String key) {
            this.question = question;
            this.key = key;
        }
    }

    public ResearchExecutionService(ResearchExecutionPort port, AuthorityRefVerifier verifier) {
        this(port, verifier, new ResearchExecutionProperties());
    }

    @Autowired
    public ResearchExecutionService(
            ResearchExecutionPort port,
            AuthorityRefVerifier verifier,
            ResearchExecutionProperties properties) {
        this.port = port;
        this.verifier = verifier;
        this.properties = properties;
    }

    public Batch execute(
            CaseAnalysisSessionDocument doc,
            List<ResearchQuestion> questions,
            String sessionId,
            String revision) {
        List<ResearchQuestion> resolvedQuestions = new ArrayList<>();
        List<AuthorityRef> verified = new ArrayList<>();
        List<AuthorityRef> audit = new ArrayList<>();
        int maxOnlineMcpCalls = properties.effectiveMaxOnlineMcpCalls();
        List<ResearchQuestion> ordered = new ArrayList<>(
                questions == null ? List.<ResearchQuestion>of() : questions);
        ordered.sort(Comparator.comparing(ResearchQuestion::getPriority,
                Comparator.nullsLast(Comparator.naturalOrder())));
        List<QuestionExecution> executions = initialize(doc, ordered, sessionId);
        int[] usedCalls = {0};
        runNormativePhase(doc, executions, usedCalls, maxOnlineMcpCalls,
                ResearchQuestion.Priority.CRITICAL, ResearchQuestion.Priority.HIGH);
        persistNormativeLegs(doc, executions, sessionId, revision);
        runCasePhase(doc, executions, usedCalls, maxOnlineMcpCalls,
                ResearchQuestion.Priority.CRITICAL, ResearchQuestion.Priority.HIGH);
        persistCaseLegs(doc, executions, sessionId);
        runNormativePhase(doc, executions, usedCalls, maxOnlineMcpCalls,
                ResearchQuestion.Priority.MEDIUM);
        persistNormativeLegs(doc, executions, sessionId, revision);
        runCasePhase(doc, executions, usedCalls, maxOnlineMcpCalls,
                ResearchQuestion.Priority.MEDIUM);
        persistCaseLegs(doc, executions, sessionId);
        finishLowAndStore(doc, executions, sessionId);
        persistNormativeLegs(doc, executions, sessionId, revision);
        persistCaseLegs(doc, executions, sessionId);

        for (QuestionExecution execution : executions) {
            ResearchQuestion question = execution.question;
            AuthorityRefVerifier.Verification result = verifier.verify(
                    question, execution.normative.hits(), execution.cases.hits(), sessionId, revision);
            ResearchQuestion resolved = result.question();
            if (execution.normative.budgetExceeded() || execution.normative.failed()) {
                if (important(question)) {
                    resolved.setCoverageStatus(ResearchQuestion.CoverageStatus.CRITICAL_GAP);
                }
            } else if (execution.cases.budgetExceeded()) {
                resolved.setCoverageStatus(ResearchQuestion.CoverageStatus.PARTIAL);
                resolved.getCoverageNotes().add(caseSkipNote(execution.skipReason));
            } else if (execution.cases.failed()) {
                resolved.setCoverageStatus(ResearchQuestion.CoverageStatus.PARTIAL);
                resolved.getCoverageNotes().add("案例检索失败未完成");
            }
            resolvedQuestions.add(resolved);
            verified.addAll(result.authorityRefs());
            audit.addAll(result.auditRefs());
        }
        if (doc != null) {
            int cacheHits = executions.stream()
                    .mapToInt(execution -> (execution.normativeCached ? 1 : 0)
                            + (execution.caseCached ? 1 : 0))
                    .sum();
            int skippedByBudget = (int) executions.stream()
                    .filter(execution -> "BUDGET".equals(execution.skipReason)).count();
            int skippedByDeadline = (int) executions.stream()
                    .filter(execution -> "DEADLINE".equals(execution.skipReason)).count();
            int onlineSearches = (int) executions.stream()
                    .flatMap(execution -> java.util.stream.Stream.of(execution.normative, execution.cases))
                    .filter(result -> result.onlineMcpCalls() > 0).count();
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("onlineMcpCalls", usedCalls[0]);
            meta.put("cacheHits", cacheHits);
            meta.put("skippedByBudget", skippedByBudget);
            meta.put("skippedByDeadline", skippedByDeadline);
            meta.put("onlineSearches", onlineSearches);
            meta.put("maxOnlineMcpCalls", maxOnlineMcpCalls);
            doc.setResearchExecutionMeta(meta);
        }
        executions.forEach(execution -> {
            inFlight.remove(execution.key + "|NORM");
            inFlight.remove(execution.key + "|CASE");
        });
        return new Batch(List.copyOf(resolvedQuestions), List.copyOf(verified), List.copyOf(audit));
    }

    private List<QuestionExecution> initialize(
            CaseAnalysisSessionDocument doc, List<ResearchQuestion> questions, String sessionId) {
        List<QuestionExecution> executions = new ArrayList<>();
        for (ResearchQuestion question : questions) {
            QuestionExecution execution = new QuestionExecution(question, cacheKey(doc, question, sessionId));
            ResearchExecutionCacheEntry normativeEntry = cached(doc, legKey(execution.key, "NORMATIVE"));
            ResearchExecutionCacheEntry caseEntry = cached(doc, legKey(execution.key, "CASE"));
            if (successfulLeg(normativeEntry)) {
                execution.normative = normativeFromCache(normativeEntry);
                execution.normativeCached = true;
            } else {
                try {
                    execution.normative = port.searchLocalNormative(doc, question);
                } catch (RuntimeException error) {
                    execution.normative = ResearchExecutionPort.SearchResult.localMiss();
                }
            }
            if (successfulLeg(caseEntry)) {
                execution.cases = caseFromCache(caseEntry);
                execution.caseCached = true;
            }
            executions.add(execution);
        }
        return executions;
    }

    private void runNormativePhase(
            CaseAnalysisSessionDocument doc,
            List<QuestionExecution> executions,
            int[] usedCalls,
            int maxCalls,
            ResearchQuestion.Priority... priorities) {
        Set<ResearchQuestion.Priority> selected = Set.of(priorities);
        for (QuestionExecution execution : executions) {
            if (execution.normativeCached || !selected.contains(execution.question.getPriority())
                    || !execution.normative.onlineRequired()) continue;
            ResearchExecutionCacheEntry completed =
                    cached(doc, legKey(execution.key, "NORMATIVE"));
            if (successfulLeg(completed)) {
                execution.normative = normativeFromCache(completed);
                execution.normativeCached = true;
                continue;
            }
            int remaining = maxCalls - usedCalls[0];
            if (remaining <= 0 || !deadlineAllowsOnline()) {
                execution.normative = ResearchExecutionPort.SearchResult.budgetFailure();
                execution.skipReason = remaining <= 0 ? "BUDGET" : "DEADLINE";
                continue;
            }
            execution.normative = sharedOnline(execution.key + "|NORM", () ->
                    port.searchOnlineNormative(doc, execution.question, remaining));
            usedCalls[0] += execution.normative.onlineMcpCalls();
        }
    }

    private void runCasePhase(
            CaseAnalysisSessionDocument doc,
            List<QuestionExecution> executions,
            int[] usedCalls,
            int maxCalls,
            ResearchQuestion.Priority... priorities) {
        Set<ResearchQuestion.Priority> selected = Set.of(priorities);
        for (QuestionExecution execution : executions) {
            if (execution.caseCached || !selected.contains(execution.question.getPriority())) continue;
            if (execution.normative.budgetExceeded() || execution.normative.failed()
                    || execution.question.getExpectedAuthorityType()
                            == ResearchQuestion.ExpectedAuthorityType.NORMATIVE) {
                execution.cases = ResearchExecutionPort.SearchResult.success(List.of());
                continue;
            }
            int remaining = maxCalls - usedCalls[0];
            if (remaining <= 0 || !deadlineAllowsOnline()) {
                execution.cases = ResearchExecutionPort.SearchResult.budgetFailure();
                execution.skipReason = remaining <= 0 ? "BUDGET" : "DEADLINE";
                continue;
            }
            execution.cases = sharedOnline(execution.key + "|CASE", () ->
                    port.searchCases(doc, execution.question, remaining));
            usedCalls[0] += execution.cases.onlineMcpCalls();
        }
    }

    private void finishLowAndStore(
            CaseAnalysisSessionDocument doc,
            List<QuestionExecution> executions,
            String sessionId) {
        for (QuestionExecution execution : executions) {
            if (execution.question.getPriority() == ResearchQuestion.Priority.LOW) {
                if (!execution.normativeCached && execution.normative.onlineRequired()) {
                    execution.normative = ResearchExecutionPort.SearchResult.budgetFailure();
                    execution.skipReason = "BUDGET";
                }
                if (!execution.caseCached) execution.cases = execution.question.getExpectedAuthorityType()
                                == ResearchQuestion.ExpectedAuthorityType.NORMATIVE
                        ? ResearchExecutionPort.SearchResult.success(List.of())
                        : ResearchExecutionPort.SearchResult.budgetFailure();
                if (execution.cases.budgetExceeded()) execution.skipReason = "BUDGET";
            }
            if (execution.cases == null) {
                execution.cases = ResearchExecutionPort.SearchResult.success(List.of());
            }
        }
    }

    private ResearchExecutionPort.SearchResult sharedOnline(
            String key, Supplier<ResearchExecutionPort.SearchResult> supplier) {
        CompletableFuture<ResearchExecutionPort.SearchResult> owner = new CompletableFuture<>();
        CompletableFuture<ResearchExecutionPort.SearchResult> existing = inFlight.putIfAbsent(key, owner);
        if (existing != null) return existing.join();
        try {
            ResearchExecutionPort.SearchResult result = supplier.get();
            owner.complete(result);
            return result;
        } catch (RuntimeException error) {
            ResearchExecutionPort.SearchResult failed = ResearchExecutionPort.SearchResult.transportFailure();
            owner.complete(failed);
            return failed;
        }
    }

    private boolean deadlineAllowsOnline() {
        var deadline = com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.current();
        return deadline == null
                || deadline.remainingTotalMs() > properties.effectiveMinRemainingDeadlineMs();
    }

    private static boolean important(ResearchQuestion question) {
        return question.getPriority() == ResearchQuestion.Priority.CRITICAL
                || question.getPriority() == ResearchQuestion.Priority.HIGH;
    }

    private static String caseSkipNote(String reason) {
        return "DEADLINE".equals(reason)
                ? "案例检索因阶段截止时间临近未完成"
                : "案例检索受预算限制未完成";
    }

    private static String cacheKey(
            CaseAnalysisSessionDocument doc, ResearchQuestion question, String sessionId) {
        String factRevision = String.valueOf(doc == null || doc.getFactRevision() == null
                ? 0L : doc.getFactRevision());
        String normalized = normalize(question.getQuery());
        return String.valueOf(sessionId) + "|" + factRevision + "|" + normalized + "|" + question.getType();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[\\s：:？?，,。.、“”\"'（）()]", "");
    }

    private static String legKey(String baseKey, String leg) {
        return baseKey + "|" + leg;
    }

    private ResearchExecutionCacheEntry cached(CaseAnalysisSessionDocument doc, String key) {
        if (doc == null || doc.getResearchExecutionCache() == null) return null;
        synchronized (doc) {
            ResearchExecutionCacheEntry entry = doc.getResearchExecutionCache().get(key);
            if (entry != null && (entry.getCachedAtEpochMs() <= 0L
                    || System.currentTimeMillis() - entry.getCachedAtEpochMs()
                            > properties.effectiveCacheTtlMs())) {
                doc.getResearchExecutionCache().remove(key);
                return null;
            }
            return entry;
        }
    }

    private void persistNormativeLegs(
            CaseAnalysisSessionDocument doc,
            List<QuestionExecution> executions,
            String sessionId,
            String revision) {
        for (QuestionExecution execution : executions) {
            if (execution.normativeCached || execution.normative == null
                    || execution.normative.onlineRequired()
                    || execution.normative.budgetExceeded()) {
                continue;
            }
            AuthorityRefVerifier.Verification verification = verifier.verify(
                    execution.question, execution.normative.hits(), List.of(), sessionId, revision);
            ResearchExecutionCacheEntry entry = storeLeg(
                    doc, execution.key, execution.question, sessionId, "NORMATIVE",
                    execution.normative.failed() ? "FAILED" : "SUCCESS",
                    execution.normative.hits());
            if (entry != null) {
                List<String> verifiedIds = verification.authorityRefs().stream()
                        .filter(ref -> ref.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE)
                        .map(AuthorityRef::getRetrievalHitId).distinct().toList();
                entry.setVerificationStatus(verifiedIds.isEmpty() ? "NO_AUTHORITY" : "VERIFIED");
                entry.setVerifiedHitIds(new ArrayList<>(verifiedIds));
            }
        }
    }

    private void persistCaseLegs(
            CaseAnalysisSessionDocument doc,
            List<QuestionExecution> executions,
            String sessionId) {
        for (QuestionExecution execution : executions) {
            if (execution.caseCached || execution.cases == null
                    || execution.question.getExpectedAuthorityType()
                            == ResearchQuestion.ExpectedAuthorityType.NORMATIVE) {
                continue;
            }
            String status = execution.cases.failed()
                    ? "FAILED"
                    : execution.cases.budgetExceeded()
                            ? ("DEADLINE".equals(execution.skipReason)
                                    ? "SKIPPED_DEADLINE" : "SKIPPED_BUDGET")
                            : "SUCCESS";
            storeLeg(doc, execution.key, execution.question, sessionId, "CASE", status,
                    execution.cases.hits());
        }
    }

    private static boolean successfulLeg(ResearchExecutionCacheEntry entry) {
        return entry != null && "SUCCESS".equals(entry.getStatus());
    }

    private static ResearchExecutionPort.SearchResult normativeFromCache(
            ResearchExecutionCacheEntry entry) {
        return ResearchExecutionPort.SearchResult.success(entry.getNormativeHits());
    }

    private static ResearchExecutionPort.SearchResult caseFromCache(
            ResearchExecutionCacheEntry entry) {
        return ResearchExecutionPort.SearchResult.success(entry.getCaseHits());
    }

    private ResearchExecutionCacheEntry storeLeg(
            CaseAnalysisSessionDocument doc,
            String baseKey,
            ResearchQuestion question,
            String sessionId,
            String leg,
            String status,
            List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> hits) {
        if (doc == null) return null;
        String key = legKey(baseKey, leg);
        ResearchExecutionCacheEntry entry = new ResearchExecutionCacheEntry();
        entry.setCacheKey(key);
        entry.setSessionId(sessionId);
        entry.setFactRevision(String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision()));
        entry.setNormalizedQuestion(normalize(question.getQuery()));
        entry.setType(question.getType());
        entry.setLeg(leg);
        entry.setStatus(status);
        entry.setCachedAtEpochMs(System.currentTimeMillis());
        if ("NORMATIVE".equals(leg)) entry.setNormativeHits(compact(hits));
        else entry.setCaseHits(compact(hits));
        synchronized (doc) {
            if (doc.getResearchExecutionCache() == null) {
                doc.setResearchExecutionCache(new LinkedHashMap<>());
            }
            String currentFactRevision = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
            doc.getResearchExecutionCache().entrySet().removeIf(cache ->
                    !currentFactRevision.equals(cache.getValue().getFactRevision())
                            || cache.getValue().getCachedAtEpochMs() <= 0L
                            || System.currentTimeMillis() - cache.getValue().getCachedAtEpochMs()
                                    > properties.effectiveCacheTtlMs());
            doc.getResearchExecutionCache().put(key, entry);
            while (doc.getResearchExecutionCache().size() > MAX_CACHE_ENTRIES) {
                doc.getResearchExecutionCache().remove(evictionKey(doc.getResearchExecutionCache()));
            }
            while (cacheTextSize(doc.getResearchExecutionCache()) > MAX_CACHE_TEXT_CHARS
                    && doc.getResearchExecutionCache().size() > 1) {
                doc.getResearchExecutionCache().remove(evictionKey(doc.getResearchExecutionCache()));
            }
            while (cacheTextSize(doc.getResearchExecutionCache()) > MAX_CACHE_TEXT_CHARS) {
                ResearchExecutionCacheEntry only =
                        doc.getResearchExecutionCache().values().iterator().next();
                if (!only.getCaseHits().isEmpty()) {
                    only.getCaseHits().remove(only.getCaseHits().size() - 1);
                } else if (!only.getNormativeHits().isEmpty()) {
                    only.getNormativeHits().remove(only.getNormativeHits().size() - 1);
                } else {
                    break;
                }
            }
        }
        return entry;
    }

    private static String evictionKey(Map<String, ResearchExecutionCacheEntry> cache) {
        return cache.entrySet().stream()
                .filter(row -> "CASE".equals(row.getValue().getLeg())
                        && !"SUCCESS".equals(row.getValue().getStatus()))
                .map(Map.Entry::getKey)
                .findFirst()
                .or(() -> cache.entrySet().stream()
                        .filter(row -> "CASE".equals(row.getValue().getLeg()))
                        .map(Map.Entry::getKey).findFirst())
                .or(() -> cache.entrySet().stream()
                        .filter(row -> !"VERIFIED".equals(row.getValue().getVerificationStatus()))
                        .map(Map.Entry::getKey).findFirst())
                .orElseGet(() -> cache.keySet().iterator().next());
    }

    private static List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> compact(
            List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> hits) {
        List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> out = new ArrayList<>();
        for (var hit : hits == null ? List.<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem>of() : hits) {
            if (hit == null || out.size() >= 12) break;
            var copy = new com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem();
            copy.setRetrievalHitId(cut(hit.getRetrievalHitId()));
            copy.setName(cut(hit.getName()));
            copy.setArticleNo(cut(hit.getArticleNo()));
            copy.setContent(cut(hit.getContent()));
            copy.setEffectiveness(cut(hit.getEffectiveness()));
            copy.setTimeliness(cut(hit.getTimeliness()));
            copy.setHistoricalCandidate(hit.getHistoricalCandidate());
            copy.setTitle(cut(hit.getTitle()));
            copy.setCaseNo(cut(hit.getCaseNo()));
            copy.setSummary(cut(hit.getSummary()));
            copy.setCourtOpinion(cut(hit.getCourtOpinion()));
            copy.setCaseOverview(cut(hit.getCaseOverview()));
            copy.setCourt(cut(hit.getCourt()));
            copy.setDecisionDate(cut(hit.getDecisionDate()));
            copy.setIssueDate(cut(hit.getIssueDate()));
            out.add(copy);
        }
        return out;
    }

    private static String cut(String value) {
        return value == null || value.length() <= MAX_TEXT_CHARS
                ? value : value.substring(0, MAX_TEXT_CHARS);
    }

    private static int cacheTextSize(Map<String, ResearchExecutionCacheEntry> cache) {
        int total = 0;
        for (ResearchExecutionCacheEntry entry : cache.values()) {
            for (var hit : entry.getNormativeHits()) total += hitTextSize(hit);
            for (var hit : entry.getCaseHits()) total += hitTextSize(hit);
        }
        return total;
    }

    private static int hitTextSize(com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem hit) {
        return length(hit.getRetrievalHitId()) + length(hit.getName()) + length(hit.getArticleNo())
                + length(hit.getContent()) + length(hit.getTitle()) + length(hit.getCaseNo())
                + length(hit.getSummary()) + length(hit.getCourtOpinion()) + length(hit.getCaseOverview())
                + length(hit.getCourt()) + length(hit.getDecisionDate()) + length(hit.getIssueDate());
    }

    private static int length(String value) {
        return value == null ? 0 : value.length();
    }

    private static ResearchQuestion copy(ResearchQuestion source) {
        ResearchQuestion copy = new ResearchQuestion();
        copy.setRqId(source.getRqId());
        copy.setQuery(source.getQuery());
        copy.setDomain(source.getDomain());
        copy.setScenarioCode(source.getScenarioCode());
        copy.setIssueIds(new ArrayList<>(source.getIssueIds()));
        copy.setElementIds(new ArrayList<>(source.getElementIds()));
        copy.setElementCodes(new ArrayList<>(source.getElementCodes()));
        copy.setType(source.getType());
        copy.setPriority(source.getPriority());
        copy.setExpectedAuthorityType(source.getExpectedAuthorityType());
        copy.setCoverageStatus(source.getCoverageStatus());
        copy.setCoverageNotes(new ArrayList<>(
                source.getCoverageNotes() == null ? List.of() : source.getCoverageNotes()));
        copy.setSessionId(source.getSessionId());
        copy.setRevision(source.getRevision());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setSourceRefs(new ArrayList<>(source.getSourceRefs()));
        return copy;
    }
}
