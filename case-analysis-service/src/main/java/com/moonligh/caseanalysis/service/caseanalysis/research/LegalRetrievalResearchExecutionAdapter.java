package com.moonligh.caseanalysis.service.caseanalysis.research;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import com.moonligh.caseanalysis.service.caseanalysis.tool.LegalRetrievalTools;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Production ResearchExecutionPort backed by the existing legal retrieval tools. */
@Component
public class LegalRetrievalResearchExecutionAdapter implements ResearchExecutionPort {
    private final LegalRetrievalTools tools;

    public LegalRetrievalResearchExecutionAdapter(LegalRetrievalTools tools) {
        this.tools = tools;
    }

    @Override
    public SearchResult searchLocalNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        if (doc == null || doc.getLegalResearchSnapshot() == null) return SearchResult.localMiss();
        List<DocumentPanelItem> catalog = fromCatalog(doc, question);
        return catalog.isEmpty() ? SearchResult.localMiss() : SearchResult.success(catalog);
    }

    @Override
    public SearchResult searchOnlineNormative(
            CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
        if (remainingOnlineCalls <= 0) return SearchResult.budgetFailure();
        try {
            LegalRetrievalTools.RetrievalHits hits =
                    tools.retrieve(doc, dispute(question), "statute", plan(question));
            return SearchResult.success(hits.statutes(), hits.mcpCalls());
        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    @Override
    public SearchResult searchNormative(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        SearchResult local = searchLocalNormative(doc, question);
        return local.onlineRequired() ? searchOnlineNormative(doc, question, Integer.MAX_VALUE) : local;
    }

    @Override
    public SearchResult searchCases(
            CaseAnalysisSessionDocument doc, ResearchQuestion question, int remainingOnlineCalls) {
        if (remainingOnlineCalls <= 0) return SearchResult.budgetFailure();
        try {
            LegalRetrievalTools.RetrievalHits hits =
                    tools.retrieve(doc, dispute(question), "case", plan(question));
            return SearchResult.success(hits.cases(), hits.mcpCalls());
        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    @Override
    public SearchResult searchCases(CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        return searchCases(doc, question, Integer.MAX_VALUE);
    }

    private static SearchResult failure(RuntimeException error) {
        String message = error.getMessage() == null ? "" : error.getMessage().toLowerCase(java.util.Locale.ROOT);
        return message.contains("budget") || message.contains("预算") || message.contains("timeout")
                ? SearchResult.budgetFailure()
                : SearchResult.transportFailure();
    }

    private static List<DocumentPanelItem> fromCatalog(
            CaseAnalysisSessionDocument doc, ResearchQuestion question) {
        Set<ContractIssueType> expected = expectedTypes(question.getElementCodes());
        List<DocumentPanelItem> out = new ArrayList<>();
        for (ResolvedIssueRule rule : doc.getLegalResearchSnapshot().resolvedRules()) {
            if (rule == null || !expected.contains(rule.issueType())) continue;
            for (AuthorityCitation citation : rule.citations()) {
                if (citation == null || citation.level() != AuthorityLevel.A_PRIMARY) continue;
                DocumentPanelItem item = DocumentPanelItem.statute(
                        citation.authorityName(), citation.articleNo(), citation.articleText(), citation.citationText());
                item.setRetrievalHitId(citation.articleId());
                item.setTimeliness(citation.effectiveStatus());
                item.setEffectiveness(citation.effectiveStatus());
                out.add(item);
            }
        }
        return out;
    }

    private static Set<ContractIssueType> expectedTypes(List<String> codes) {
        java.util.LinkedHashSet<ContractIssueType> out = new java.util.LinkedHashSet<>();
        for (String code : codes == null ? List.<String>of() : codes) {
            switch (code) {
                case "OBLIGATION_TRIGGER", "SERVICE_FEE_TRIGGER", "SALE_PRICE" ->
                        out.add(ContractIssueType.PRICE_PAYMENT_DUE);
                case "GOODS_DELIVERY", "INSPECTION_ACCEPTANCE", "SERVICE_ACCEPTANCE", "SERVICE_PERFORMANCE" ->
                        out.add(ContractIssueType.DELIVERY_ACCEPTANCE);
                case "QUALITY_OBJECTION_WARRANTY", "SALE_QUANTITY_QUALITY" ->
                        out.add(ContractIssueType.QUALITY_DEFECT);
                case "DEFENCE_EXEMPTION", "COOPERATION_OBLIGATION" ->
                        out.add(ContractIssueType.THIRD_PARTY_PAYMENT_CONDITION);
                case "BREACH", "LOSS", "LIABILITY_SCOPE" -> out.add(ContractIssueType.DEFAULT_NOTICE);
                default -> { }
            }
        }
        return out;
    }

    private static CaseDisputeItem dispute(ResearchQuestion question) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId(question.getRqId());
        item.setCanonicalIssueId(question.getIssueIds().isEmpty() ? null : question.getIssueIds().get(0));
        item.setTitle(question.getQuery());
        item.setRetrievalQuery(question.getQuery());
        return item;
    }

    private static LegalRetrievalPlan plan(ResearchQuestion question) {
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        plan.setPlanId("rq-plan:" + question.getRqId());
        plan.setIssueId(question.getRqId());
        plan.setIssueTitle(question.getQuery());
        plan.setRetrievalRunId("rq:" + question.getRevision());
        plan.setLegalQuestion(question.getQuery());
        plan.setStatuteQuery(question.getQuery());
        plan.setCaseQuery(question.getQuery());
        plan.setNeedsExactArticle(true);
        plan.setMode("CANONICAL_RQ");
        return plan;
    }
}
