package com.moonligh.caseanalysis.service.caseanalysis.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResearchExecutionServiceTest {

    @Test
    void executesEachQuestionNormativeFirstAndKeepsOwnership() {
        List<String> events = new ArrayList<>();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                events.add(question.getRqId() + ":normative:" + question.getQuery());
                return SearchResult.success(List.of(statute(question.getRqId())));
            }

            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                events.add(question.getRqId() + ":case:" + question.getQuery());
                return SearchResult.success(List.of());
            }
        };
        ResearchExecutionService service = new ResearchExecutionService(port, new AuthorityRefVerifier());
        ResearchQuestion first = question("rq-1", "付款请求权基础");
        ResearchQuestion second = question("rq-2", "付款抗辩规则");

        ResearchExecutionService.Batch result = service.execute(
                new CaseAnalysisSessionDocument(), List.of(first, second), "session-1", "4");

        assertEquals(List.of(
                "rq-1:normative:付款请求权基础", "rq-2:normative:付款抗辩规则",
                "rq-1:case:付款请求权基础", "rq-2:case:付款抗辩规则"), events);
        assertEquals(2, result.auditRefs().size());
        assertTrue(result.auditRefs().stream().allMatch(ref ->
                ref.getIssueIds().equals(List.of("issue-" + ref.getRqId().substring(3)))
                        && ref.getRetrievalHitId().equals("law-" + ref.getRqId())));
        assertTrue(result.questions().stream()
                .allMatch(q -> q.getCoverageStatus() == ResearchQuestion.CoverageStatus.PARTIAL));
    }

    @Test
    void budgetFailureProducesReachableCriticalGapWithoutCaseSearch() {
        List<String> events = new ArrayList<>();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                events.add("normative");
                return SearchResult.budgetFailure();
            }

            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                events.add("case");
                return SearchResult.success(List.of());
            }
        };

        ResearchExecutionService.Batch result = new ResearchExecutionService(port, new AuthorityRefVerifier())
                .execute(new CaseAnalysisSessionDocument(), List.of(question("rq-1", "q")), "s", "1");

        assertEquals(List.of("normative"), events);
        assertEquals(ResearchQuestion.CoverageStatus.CRITICAL_GAP, result.questions().get(0).getCoverageStatus());
    }

    @Test
    void freezesByFactRevisionAndSeparatesPrimaryCounterCacheKeys() {
        java.util.concurrent.atomic.AtomicInteger normativeCalls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger caseCalls = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                normativeCalls.incrementAndGet();
                return SearchResult.success(List.of(statute(question.getType().name())));
            }

            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                caseCalls.incrementAndGet();
                return SearchResult.success(List.of());
            }
        };
        ResearchExecutionService service = new ResearchExecutionService(port, new AuthorityRefVerifier());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("session-1");
        doc.setFactRevision(11L);
        ResearchQuestion primary = question("rq-primary", "相同法律问题");
        ResearchQuestion counter = question("rq-counter", "相同法律问题");
        counter.setType(ResearchQuestion.Type.COUNTER);

        service.execute(doc, List.of(primary, counter), "session-1", "1");
        service.execute(doc, List.of(primary, counter), "session-1", "2");

        assertEquals(2, normativeCalls.get());
        assertEquals(2, caseCalls.get());
        assertEquals(4, doc.getResearchExecutionCache().size());
    }

    @Test
    void deduplicatesConcurrentExecutionForSameFrozenKey() throws Exception {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                calls.incrementAndGet();
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return SearchResult.transportFailure();
                }
                return SearchResult.success(List.of(statute("shared")));
            }

            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.success(List.of());
            }
        };
        ResearchExecutionService service = new ResearchExecutionService(port, new AuthorityRefVerifier());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s");
        doc.setFactRevision(1L);
        ResearchQuestion question = question("rq-1", "并发问题");
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> service.execute(doc, List.of(question), "s", "1"));
            entered.await();
            var second = pool.submit(() -> service.execute(doc, List.of(question), "s", "1"));
            release.countDown();
            first.get();
            second.get();
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, calls.get());
    }

    @Test
    void runtimeRetrievalFailureBecomesCriticalGapAndInFlightIsReleased() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                if (calls.incrementAndGet() == 1) throw new IllegalStateException("MCP jitter");
                return SearchResult.success(List.of(statute("recovered")));
            }
            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.success(List.of());
            }
        };
        ResearchExecutionService service = new ResearchExecutionService(port, new AuthorityRefVerifier());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        ResearchQuestion question = question("rq-1", "抖动");

        var failed = service.execute(doc, List.of(question), "s", "1");
        service.execute(doc, List.of(question), "s", "1");

        assertEquals(ResearchQuestion.CoverageStatus.CRITICAL_GAP,
                failed.questions().get(0).getCoverageStatus());
        assertEquals(2, calls.get());
    }

    @Test
    void enforcesGlobalBudgetPriorityAndRecordsRealTelemetry() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                calls.incrementAndGet();
                return SearchResult.success(List.of(statute(question.getRqId())), 1);
            }
            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                calls.incrementAndGet();
                return SearchResult.success(List.of(), 1);
            }
        };
        List<ResearchQuestion> questions = new ArrayList<>();
        ResearchQuestion low = question("rq-low", "低优先");
        low.setPriority(ResearchQuestion.Priority.LOW);
        questions.add(low);
        for (int i = 0; i < 8; i++) questions.add(question("rq-" + i, "高优先" + i));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        new ResearchExecutionService(port, new AuthorityRefVerifier())
                .execute(doc, questions, "s", "1");

        assertTrue(calls.get() <= ResearchExecutionService.DEFAULT_MAX_ONLINE_MCP_CALLS);
        assertEquals(calls.get(), doc.getResearchExecutionMeta().get("onlineMcpCalls"));
        assertTrue(((Number) doc.getResearchExecutionMeta().get("skippedByBudget")).intValue() > 0);
    }

    @Test
    void persistentCacheIsCompactBoundedAndPrunedAcrossFactRevisions() {
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                DocumentPanelItem hit = statute(question.getRqId());
                hit.setContent("x".repeat(5000));
                return SearchResult.success(List.of(hit));
            }
            @Override
            public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.success(List.of());
            }
        };
        ResearchExecutionService service = new ResearchExecutionService(port, new AuthorityRefVerifier());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setFactRevision(1L);
        for (int i = 0; i < 70; i++) {
            ResearchQuestion q = question("rq-" + i, "问题" + i);
            q.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.NORMATIVE);
            service.execute(doc, List.of(q), "s", "1");
        }
        assertEquals(ResearchExecutionService.MAX_CACHE_ENTRIES, doc.getResearchExecutionCache().size());
        assertTrue(doc.getResearchExecutionCache().values().stream()
                .flatMap(entry -> entry.getNormativeHits().stream())
                .allMatch(hit -> hit.getContent().length() <= ResearchExecutionService.MAX_TEXT_CHARS));

        doc.setFactRevision(2L);
        ResearchQuestion next = question("rq-next", "新revision");
        next.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.NORMATIVE);
        service.execute(doc, List.of(next), "s", "2");
        assertEquals(1, doc.getResearchExecutionCache().size());
        assertTrue(doc.getResearchExecutionCache().values().stream()
                .allMatch(entry -> "2".equals(entry.getFactRevision())));
    }

    @Test
    void twentyQuestionsAllReceiveLocalNormativeHitsWithoutSpendingOnlineBudget() {
        java.util.concurrent.atomic.AtomicInteger onlineCalls = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.success(List.of(statute(question.getRqId())));
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                onlineCalls.incrementAndGet();
                return SearchResult.success(List.of(), 1);
            }
            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                onlineCalls.incrementAndGet();
                return SearchResult.success(List.of(), 1);
            }
        };
        List<ResearchQuestion> questions = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            ResearchQuestion q = question("rq-local-" + i, "本地问题" + i);
            q.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.NORMATIVE);
            if (i >= 15) q.setPriority(ResearchQuestion.Priority.LOW);
            questions.add(q);
        }
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        var result = new ResearchExecutionService(
                port, new AuthorityRefVerifier(), new ResearchExecutionProperties())
                .execute(doc, questions, "s", "1");

        assertEquals(20, result.questions().size());
        assertEquals(0, onlineCalls.get());
        assertEquals(0, doc.getResearchExecutionMeta().get("onlineMcpCalls"));
        assertTrue(result.questions().stream()
                .noneMatch(q -> q.getCoverageStatus() == ResearchQuestion.CoverageStatus.CRITICAL_GAP));
    }

    @Test
    void deductsActualMcpCallsAndSkipsUnmappedQuestionsAtConfiguredLimit() {
        ResearchExecutionProperties properties = new ResearchExecutionProperties();
        properties.setMaxOnlineMcpCalls(3);
        java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                int call = attempts.incrementAndGet();
                int used = call == 1 ? 2 : 1;
                assertTrue(used <= remainingOnlineCalls);
                return SearchResult.success(List.of(statute(question.getRqId())), used);
            }
            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                throw new AssertionError("normative-only questions must not run cases");
            }
        };
        List<ResearchQuestion> questions = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ResearchQuestion q = question("rq-online-" + i, "未映射" + i);
            q.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.NORMATIVE);
            questions.add(q);
        }
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        var result = new ResearchExecutionService(port, new AuthorityRefVerifier(), properties)
                .execute(doc, questions, "s", "1");

        assertEquals(2, attempts.get());
        assertEquals(3, doc.getResearchExecutionMeta().get("onlineMcpCalls"));
        assertEquals(3, doc.getResearchExecutionMeta().get("maxOnlineMcpCalls"));
        assertEquals(3, doc.getResearchExecutionMeta().get("skippedByBudget"));
        assertEquals(3, result.questions().stream()
                .filter(q -> q.getCoverageStatus() == ResearchQuestion.CoverageStatus.CRITICAL_GAP).count());
    }

    @Test
    void reservesNormativeBudgetFairlyForTwentyTortElementsPrimaryAndCounter() {
        ResearchExecutionProperties properties = new ResearchExecutionProperties();
        assertEquals(64, properties.getMaxOnlineMcpCalls());
        java.util.Set<String> normativeAttempts = new java.util.LinkedHashSet<>();
        java.util.Set<String> caseAttempts = new java.util.LinkedHashSet<>();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                normativeAttempts.add(question.getRqId());
                return SearchResult.success(List.of(statute(question.getRqId())), 1);
            }
            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                caseAttempts.add(question.getRqId());
                return SearchResult.success(List.of(), 1);
            }
        };
        List<ResearchQuestion> questions = new ArrayList<>();
        for (int element = 0; element < 20; element++) {
            for (ResearchQuestion.Type type :
                    List.of(ResearchQuestion.Type.PRIMARY, ResearchQuestion.Type.COUNTER)) {
                ResearchQuestion q = question(
                        "rq-tort-" + element + "-" + type, "侵权人身损害要件" + element);
                q.setDomain("TORT");
                q.setScenarioCode("PERSONAL_INJURY");
                q.setType(type);
                q.setPriority(element % 2 == 0
                        ? ResearchQuestion.Priority.CRITICAL : ResearchQuestion.Priority.HIGH);
                questions.add(q);
            }
        }
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        var result = new ResearchExecutionService(port, new AuthorityRefVerifier(), properties)
                .execute(doc, questions, "tort-session", "1");

        assertEquals(40, normativeAttempts.size());
        assertEquals(24, caseAttempts.size());
        assertEquals(64, doc.getResearchExecutionMeta().get("onlineMcpCalls"));
        assertTrue(result.questions().stream().allMatch(q ->
                q.getCoverageStatus() != ResearchQuestion.CoverageStatus.CRITICAL_GAP));
    }

    @Test
    void skippedCaseKeepsVerifiedNormativeCoveragePartialWithMetadata() {
        ResearchExecutionProperties properties = new ResearchExecutionProperties();
        properties.setMaxOnlineMcpCalls(1);
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                return SearchResult.success(List.of(statute("norm")), 1);
            }
        };

        var result = new ResearchExecutionService(port, new AuthorityRefVerifier(), properties)
                .execute(new CaseAnalysisSessionDocument(), List.of(question("rq-1", "侵权规范")), "s", "1");

        ResearchQuestion resolved = result.questions().get(0);
        assertEquals(ResearchQuestion.CoverageStatus.PARTIAL, resolved.getCoverageStatus());
        assertTrue(resolved.getCoverageNotes().contains("案例检索受预算限制未完成"));
        assertTrue(result.verifiedRefs().stream().anyMatch(ref ->
                ref.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE));
    }

    @Test
    void nearStageDeadlineStopsStartingOnlineResearch() throws Exception {
        java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                attempts.incrementAndGet();
                return SearchResult.success(List.of(statute("late")), 1);
            }
        };
        var deadline = com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline.start(
                "research", 1, 1, 1, 1);
        com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.bind(deadline);
        Thread.sleep(3);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        try {
            new ResearchExecutionService(port, new AuthorityRefVerifier())
                    .execute(doc, List.of(question("rq-1", "临近截止")), "s", "1");
        } finally {
            com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.clear();
        }

        assertEquals(0, attempts.get());
        assertEquals(1, doc.getResearchExecutionMeta().get("skippedByDeadline"));
    }

    @Test
    void secondRunReusesVerifiedNormativeLegAndKeepsCaseRetryable() {
        ResearchExecutionProperties properties = new ResearchExecutionProperties();
        properties.setMaxOnlineMcpCalls(1);
        java.util.concurrent.atomic.AtomicInteger normativeCalls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger caseCalls = new java.util.concurrent.atomic.AtomicInteger();
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                normativeCalls.incrementAndGet();
                return SearchResult.success(List.of(statute("stable")), 1);
            }
            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                caseCalls.incrementAndGet();
                return SearchResult.success(List.of(), 1);
            }
        };
        ResearchExecutionService service =
                new ResearchExecutionService(port, new AuthorityRefVerifier(), properties);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setFactRevision(7L);
        ResearchQuestion question = question("rq-stable", "侵权责任规范");

        var first = service.execute(doc, List.of(question), "s", "1");
        properties.setMaxOnlineMcpCalls(0);
        var second = service.execute(doc, List.of(question), "s", "2");

        assertEquals(1, normativeCalls.get());
        assertEquals(0, caseCalls.get());
        assertEquals(ResearchQuestion.CoverageStatus.PARTIAL, first.questions().get(0).getCoverageStatus());
        assertEquals(ResearchQuestion.CoverageStatus.PARTIAL, second.questions().get(0).getCoverageStatus());
        assertEquals(1, second.verifiedRefs().stream().filter(ref ->
                ref.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE).count());
        assertTrue(doc.getResearchExecutionCache().keySet().stream()
                .anyMatch(key -> key.endsWith("|NORMATIVE")));
        assertTrue(doc.getResearchExecutionCache().values().stream()
                .anyMatch(entry -> "NORMATIVE".equals(entry.getLeg())
                        && "VERIFIED".equals(entry.getVerificationStatus())
                        && entry.getVerifiedHitIds().equals(List.of("law-stable"))));
        assertTrue(doc.getResearchExecutionCache().values().stream()
                .anyMatch(entry -> "CASE".equals(entry.getLeg())
                        && entry.getStatus().startsWith("SKIPPED")));
        var issue = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue();
        issue.setIssueId("issue-stable");
        issue.setElementIds(List.of("element-rq-stable"));
        issue.setDependsOnIssueIds(List.of());
        var element = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement();
        element.setElementId("element-rq-stable");
        element.setSupportStatus(com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus.SUPPORTED);
        var compiler = new com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler();
        var firstConclusion = compiler.compile(
                issue, List.of(element), first.questions(), first.verifiedRefs(), null, "s", "1");
        var secondConclusion = compiler.compile(
                issue, List.of(element), second.questions(), second.verifiedRefs(), null, "s", "2");
        assertEquals(firstConclusion.getConclusionType(), secondConclusion.getConclusionType());
        assertEquals(
                com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion.ConclusionType.SUPPORTIVE,
                secondConclusion.getConclusionType());
    }

    @Test
    void capacityPrunePreservesVerifiedNormativeLegsBeforeCaseLegs() {
        ResearchExecutionProperties properties = new ResearchExecutionProperties();
        properties.setMaxOnlineMcpCalls(80);
        ResearchExecutionPort port = new ResearchExecutionPort() {
            @Override
            public SearchResult searchLocalNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question) {
                return SearchResult.localMiss();
            }
            @Override
            public SearchResult searchOnlineNormative(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                return SearchResult.success(List.of(statute(question.getRqId())), 1);
            }
            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
                return SearchResult.success(List.of(), 1);
            }
        };
        List<ResearchQuestion> questions = new ArrayList<>();
        for (int i = 0; i < 40; i++) questions.add(question("rq-cap-" + i, "容量问题" + i));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        new ResearchExecutionService(port, new AuthorityRefVerifier(), properties)
                .execute(doc, questions, "s", "1");

        assertEquals(ResearchExecutionService.MAX_CACHE_ENTRIES, doc.getResearchExecutionCache().size());
        assertEquals(40, doc.getResearchExecutionCache().values().stream()
                .filter(entry -> "NORMATIVE".equals(entry.getLeg())
                        && "VERIFIED".equals(entry.getVerificationStatus())).count());
    }

    private static ResearchQuestion question(String id, String query) {
        ResearchQuestion question = new ResearchQuestion();
        question.setRqId(id);
        question.setIssueIds(List.of("issue-" + id.substring(3)));
        question.setElementIds(List.of("element-" + id));
        question.setType(ResearchQuestion.Type.PRIMARY);
        question.setPriority(ResearchQuestion.Priority.CRITICAL);
        question.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.BOTH);
        question.setQuery(query);
        return question;
    }

    private static DocumentPanelItem statute(String suffix) {
        DocumentPanelItem item = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第五百零九条",
                "当事人应当按照约定全面履行自己的义务，并遵循诚信原则履行通知、协助、保密等义务。", null);
        item.setRetrievalHitId("law-" + suffix);
        item.setTimeliness("现行有效");
        item.setEffectiveness("法律");
        return item;
    }
}
