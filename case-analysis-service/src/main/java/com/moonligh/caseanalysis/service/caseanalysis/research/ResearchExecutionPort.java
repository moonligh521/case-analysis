package com.moonligh.caseanalysis.service.caseanalysis.research;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;

/** Per-question research boundary. Normative and case calls are deliberately separate. */
public interface ResearchExecutionPort {
    default SearchResult searchLocalNormative(
            CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        return SearchResult.localMiss();
    }

    default SearchResult searchOnlineNormative(
            CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
        return searchNormative(doc, question);
    }

    default SearchResult searchCases(
            CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
        return searchCases(doc, question);
    }

    /** Compatibility facade for existing adapters/tests. New implementations should split local/online. */
    default SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        return SearchResult.transportFailure();
    }

    default SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        return SearchResult.transportFailure();
    }

    record SearchResult(
            List<DocumentPanelItem> hits,
            boolean budgetExceeded,
            boolean failed,
            int onlineMcpCalls,
            boolean onlineRequired) {
        public SearchResult(List<DocumentPanelItem> hits, boolean budgetExceeded, boolean failed) {
            this(hits, budgetExceeded, failed, 0, false);
        }

        public SearchResult(
                List<DocumentPanelItem> hits, boolean budgetExceeded, boolean failed, int onlineMcpCalls) {
            this(hits, budgetExceeded, failed, onlineMcpCalls, false);
        }

        public SearchResult {
            hits = hits == null ? List.of() : List.copyOf(hits);
            onlineMcpCalls = Math.max(0, onlineMcpCalls);
        }

        public static SearchResult success(List<DocumentPanelItem> hits) {
            return success(hits, 0);
        }

        public static SearchResult success(List<DocumentPanelItem> hits, int onlineMcpCalls) {
            return new SearchResult(hits, false, false, onlineMcpCalls, false);
        }

        public static SearchResult localMiss() {
            return new SearchResult(List.of(), false, false, 0, true);
        }

        public static SearchResult budgetFailure() {
            return new SearchResult(List.of(), true, false, 0);
        }

        public static SearchResult transportFailure() {
            return new SearchResult(List.of(), false, true, 0);
        }
    }
}
