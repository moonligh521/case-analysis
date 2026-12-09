package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P07 projects only verified authority cards already selected by P05. */
@Component
public class LawApplicationProjector implements ResultTabProjector {
    public static final Set<String> ASSERTION_FIELDS = Set.of();
    public static final Set<String> QUOTED_FIELDS = Set.of("title", "articleOrCaseNo");
    public static final Set<String> NON_ASSERTION_FIELDS =
            Set.of("effectiveStatus", "validationStatus", "riskBoundary");

    @Override
    public ResultProjectionTab tab() {
        return ResultProjectionTab.P07;
    }

    @Override
    public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
        Set<String> selected = new LinkedHashSet<>();
        context.getIssueConclusions().forEach(conclusion -> {
            selected.addAll(conclusion.getAuthorityRefs());
            selected.addAll(conclusion.getCounterAuthorityRefs());
        });
        List<Map<String, Object>> statutes = new ArrayList<>();
        List<Map<String, Object>> cases = new ArrayList<>();
        List<String> sourceIds = new ArrayList<>();
        for (AuthorityRef ref : context.getVerifiedAuthorityRefs()) {
            if (!selected.contains(ref.getRetrievalHitId())) continue;
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("sessionId", context.getSessionId());
            card.put("issueRevision", context.getIssueRevision());
            card.put("issueIds", ref.getIssueIds());
            card.put("canonicalIds", List.of(ref.getRetrievalHitId()));
            card.put("sourceRefs", authoritySourceRefs(ref));
            card.put("retrievalHitId", ref.getRetrievalHitId());
            card.put("title", ref.getTitle());
            card.put("articleOrCaseNo", ref.getArticleOrCaseNo());
            card.put("effectiveStatus", ref.getEffectiveStatus());
            card.put("validationStatus", ref.getValidationStatus().name());
            card.put("riskBoundary", "仅引用已核验法源，未核验依据保持待核，不得作为确定支持");
            if (ref.getAuthorityType() == AuthorityRef.AuthorityType.CASE) cases.add(card);
            else statutes.add(card);
            sourceIds.add(ref.getRetrievalHitId());
        }
        CaseAnalysisResults.LawApplyBlock block = new CaseAnalysisResults.LawApplyBlock();
        block.setStatutes(statutes);
        block.setCases(cases);
        if (statutes.isEmpty() && cases.isEmpty()) {
            block.setEmptyHint("NO_VERIFIED_AUTHORITY: 当前 IssueConclusion 未引用已核验法源。");
        }
        List<SourceRef> refs = ProjectionSupport.sourceRefs(context);
        if (sourceIds.isEmpty()) {
            sourceIds.addAll(ProjectionSupport.sourceIds(refs));
        }
        block.setSourceIds(sourceIds);
        block.setSessionId(context.getSessionId());
        block.setIssueRevision(context.getIssueRevision());
        block.setIssueIds(ProjectionSupport.issueIds(context));
        block.setCanonicalIds(ProjectionSupport.canonicalIds(context));
        block.setSourceRefs(refs);
        results.setLawApply(block);
    }

    /** 法源卡片必须自带可校验 RETRIEVAL_HIT，避免空/残缺 sourceRefs 触发 SOURCE_MISSING。 */
    private static List<SourceRef> authoritySourceRefs(AuthorityRef ref) {
        List<SourceRef> refs = IssueConclusionProjectionContext.safeRefs(ref.getSourceRefs());
        if (!refs.isEmpty()) {
            return refs;
        }
        if (!StringUtils.hasText(ref.getRetrievalHitId())) {
            return List.of();
        }
        return List.of(new SourceRef(
                null,
                null,
                null,
                null,
                null,
                ref.getTextAnchor(),
                null,
                SourceRefType.RETRIEVAL_HIT,
                ref.getRetrievalHitId()));
    }
}
