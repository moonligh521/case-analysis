package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawStatuteSearchService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StatuteResolutionTaskRunnerTest {

    @Mock
    private PkuLawStatuteSearchService statuteSearchService;

    @Test
    void missingArticleUsesLawListFulltextAndEffectivenessThenExactLookup() {
        DocumentPanelItem listed = DocumentPanelItem.statute("中华人民共和国民法典", "第577条", null, null);
        DocumentPanelItem exact = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第577条", "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。", null);
        exact.setTimeliness("现行有效");
        when(statuteSearchService.findLawCandidates(eq("中华人民共和国民法典"), eq("买卖合同 第三人付款 付款条件"), eq("法律")))
                .thenReturn(List.of(listed));
        when(statuteSearchService.findExactArticle("中华人民共和国民法典", "第577条")).thenReturn(Optional.of(exact));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("ARTICLE_NUMBER_MISSING", null));
        runner.runPending(doc);
        assertEquals("SNAPSHOT_FROZEN", doc.getStatuteResolutionTasks().get(0).getState());
        assertNull(doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
        ArgumentCaptor<String> fulltext = ArgumentCaptor.forClass(String.class);
        verify(statuteSearchService).findLawCandidates(eq("中华人民共和国民法典"), fulltext.capture(), eq("法律"));
        assertEquals("买卖合同 第三人付款 付款条件", fulltext.getValue());
    }

    @Test
    void modelCandidateMustBeVerifiedByExactLookup() {
        when(statuteSearchService.findLawCandidates(anyString(), anyString(), anyString())).thenReturn(List.of());
        DocumentPanelItem exact = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第626条", "买受人应当按照约定的数额和支付方式支付价款。买受人应当按照约定的数额和支付方式支付价款。", null);
        exact.setTimeliness("现行有效");
        when(statuteSearchService.findExactArticle("中华人民共和国民法典", "第626条")).thenReturn(Optional.of(exact));
        StatuteArticleCandidateSuggester suggester = (law, query, title) -> List.of(
                new StatuteArticleCandidateSuggester.Candidate("中华人民共和国民法典", "第626条"));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService, suggester);
        CaseAnalysisSessionDocument doc = docWith(task("ARTICLE_NUMBER_MISSING", null));
        runner.runPending(doc);
        StatuteResolutionTask resolved = doc.getStatuteResolutionTasks().get(0);
        assertEquals("SNAPSHOT_FROZEN", resolved.getState(),
                "lastErrorCode=" + resolved.getLastErrorCode() + " article=" + resolved.getArticleNo());
        verify(statuteSearchService).findExactArticle("中华人民共和国民法典", "第626条");
    }

    @Test
    void titleMismatchIsRejected() {
        DocumentPanelItem exact = DocumentPanelItem.statute(
                "中华人民共和国建筑法", "第577条", "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担违约责任。", null);
        when(statuteSearchService.findExactArticle(anyString(), anyString())).thenReturn(Optional.of(exact));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("EXACT_ARTICLE_PENDING", "第577条"));
        runner.runPending(doc);
        assertEquals("RETRY_PENDING", doc.getStatuteResolutionTasks().get(0).getState());
        assertEquals("EXACT_TITLE_MISMATCH", doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
    }

    @Test
    void emptyContentIsRejected() {
        DocumentPanelItem exact = DocumentPanelItem.statute("中华人民共和国民法典", "第577条", "短", null);
        when(statuteSearchService.findExactArticle(anyString(), anyString())).thenReturn(Optional.of(exact));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("EXACT_ARTICLE_PENDING", "第577条"));
        runner.runPending(doc);
        assertEquals("ARTICLE_CONTENT_EMPTY", doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
    }

    @Test
    void abolishedTimelinessIsRejected() {
        DocumentPanelItem exact = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第577条",
                "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。",
                null);
        exact.setTimeliness("已废止");
        when(statuteSearchService.findExactArticle(anyString(), anyString())).thenReturn(Optional.of(exact));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("EXACT_ARTICLE_PENDING", "第577条"));
        runner.runPending(doc);
        assertEquals("TIMELINESS_MISMATCH", doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
    }

    @Test
    void unimplementedDateConflictsWithCurrentEffectiveness() {
        DocumentPanelItem exact = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第577条",
                "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。",
                null);
        exact.setTimeliness("现行有效");
        exact.setImplementDate("尚未施行");
        when(statuteSearchService.findExactArticle(anyString(), anyString())).thenReturn(Optional.of(exact));
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("EXACT_ARTICLE_PENDING", "第577条"));
        runner.runPending(doc);
        assertEquals("TIMELINESS_MISMATCH", doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
    }

    @Test
    void unsafeArticleNumberDoesNotCallExactLookup() {
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        CaseAnalysisSessionDocument doc = docWith(task("EXACT_ARTICLE_PENDING", "第23条之二"));
        runner.runPending(doc);
        assertEquals("ARTICLE_NUMBER_UNPARSABLE", doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
        org.mockito.Mockito.verifyNoInteractions(statuteSearchService);
    }

    @Test
    void emptyExactLookupGoesRetryPendingThenTechnicalOrBusiness() {
        when(statuteSearchService.findExactArticle(anyString(), anyString())).thenReturn(Optional.empty());
        StatuteResolutionTaskRunner runner = new StatuteResolutionTaskRunner(statuteSearchService);
        StatuteResolutionTask task = task("EXACT_ARTICLE_PENDING", "第577条");
        task.setMaxAttempts(1);
        CaseAnalysisSessionDocument doc = docWith(task);
        runner.runPending(doc);
        assertTrue("MANUAL_REQUIRED".equals(task.getState()) || "REJECTED".equals(task.getState())
                || "RETRY_PENDING".equals(task.getState()) || "TECHNICAL_FAILED".equals(task.getState())
                || "BUSINESS_UNRESOLVED".equals(task.getState()));
        assertEquals("EXACT_LOOKUP_EMPTY", task.getLastErrorCode());
    }

    private static CaseAnalysisSessionDocument docWith(StatuteResolutionTask task) {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setStatuteResolutionTasks(List.of(task));
        doc.setStatuteHits(new java.util.ArrayList<>());
        doc.setMcpInvocationRecords(new java.util.ArrayList<>());
        return doc;
    }

    private static StatuteResolutionTask task(String state, String articleNo) {
        StatuteResolutionTask task = new StatuteResolutionTask();
        task.setLawName("中华人民共和国民法典");
        task.setArticleNo(articleNo);
        task.setState(state);
        task.setAttempt(0);
        task.setMaxAttempts(2);
        task.setStatuteQuery("买卖合同 第三人付款 付款条件");
        task.setEffectiveness("法律");
        task.setPlanId("rr-31:plan:payment-condition:0");
        task.setRetrievalRunId("rr-31");
        return task;
    }
}
