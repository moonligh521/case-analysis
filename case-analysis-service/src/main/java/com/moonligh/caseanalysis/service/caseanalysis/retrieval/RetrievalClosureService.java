package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LawApplyHitFilter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P05 检索闭环：校验 lawId/article/caseNo，冻结命中，登记 usedBy。
 * 仅 {@link RetrievalClosureStatus#CLOSED} 允许下游引用。
 */
@Component
public class RetrievalClosureService {

    /**
     * 设计中的 RetrievalSnapshot：一次争点检索的冻结输入（与 analysis.RetrievalSnapshot 区分）。
     */
    public record RetrievalSnapshot(
            String retrievalRunId,
            List<DocumentPanelItem> statutes,
            List<DocumentPanelItem> cases,
            boolean infrastructureFailed) {

        public RetrievalSnapshot {
            statutes = statutes == null ? List.of() : List.copyOf(statutes);
            cases = cases == null ? List.of() : List.copyOf(cases);
        }

        public static RetrievalSnapshot of(
                String retrievalRunId, List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases) {
            return new RetrievalSnapshot(retrievalRunId, statutes, cases, false);
        }

        public static RetrievalSnapshot failed(String retrievalRunId) {
            return new RetrievalSnapshot(retrievalRunId, List.of(), List.of(), true);
        }
    }

    public RetrievalClosure resolve(IssueCandidate issue, RetrievalSnapshot snapshot) {
        String issueCode = issue == null ? "" : issue.issueCode();
        if (snapshot == null || snapshot.infrastructureFailed()) {
            return new RetrievalClosure(
                    issueCode,
                    RetrievalClosureStatus.FAILED,
                    List.of(),
                    List.of(),
                    List.of("RETRIEVAL_INFRA_FAILED"),
                    List.of());
        }

        List<DocumentPanelItem> frozenStatutes = freezeStatutes(snapshot.statutes());
        List<DocumentPanelItem> frozenCases = freezeCases(snapshot.cases());
        List<String> reasons = new ArrayList<>();

        if (frozenStatutes.isEmpty() && !snapshot.statutes().isEmpty()) {
            reasons.add("NO_VERIFIED_ARTICLE: lawId/name+article 未通过精确校验，未命中来源不可引用");
        }
        if (frozenCases.isEmpty() && !snapshot.cases().isEmpty()) {
            reasons.add("NO_AUDITABLE_CASE: caseNo/法院/日期/摘要未通过精确校验，未命中来源不可引用");
        }

        RetrievalClosureStatus status;
        if (!frozenStatutes.isEmpty() || !frozenCases.isEmpty()) {
            status = RetrievalClosureStatus.CLOSED;
        } else if (snapshot.statutes().isEmpty() && !snapshot.cases().isEmpty()) {
            status = RetrievalClosureStatus.NO_ANALOGOUS_CASE;
            reasons.add("NO_ANALOGOUS_CASE: 类案未命中可审计裁判");
        } else {
            status = RetrievalClosureStatus.NO_CITABLE_LAW;
            if (reasons.stream().noneMatch(r -> r.startsWith("NO_CITABLE_LAW"))) {
                reasons.add("NO_CITABLE_LAW: 无法规精确命中");
            }
        }

        return new RetrievalClosure(issueCode, status, frozenStatutes, frozenCases, reasons, List.of());
    }

    /** 未在冻结集中的来源不得被下游引用。 */
    public boolean canCite(RetrievalClosure closure, String retrievalHitId) {
        return closure != null && closure.containsHitId(retrievalHitId);
    }

    public RetrievalClosureRecord toRecord(
            IssueCandidate issue, RetrievalClosure closure, String planId, String retrievalRunId) {
        RetrievalClosureRecord record = new RetrievalClosureRecord();
        record.setPlanId(planId);
        record.setIssueId(issue == null ? null : issue.issueCode());
        record.setRetrievalRunId(retrievalRunId);
        if (closure == null) {
            record.setClosureStatus(RetrievalClosureStatus.FAILED.name());
            return record;
        }
        record.setClosureStatus(closure.status().name());
        record.setStatuteCandidates(closure.frozenStatutes().size());
        record.setCaseCandidates(closure.frozenCases().size());
        record.setVerifiedArticles(closure.frozenStatutes().size());
        record.setAuditableCases(closure.frozenCases().size());
        if (closure.frozenStatutes().isEmpty()) {
            record.setStatuteStatus(RetrievalHitLifecycle.NO_CITABLE_LAW.name());
        } else {
            // 废弃 CITABLE_FOR_P07：仅 SNAPSHOT_FROZEN 可被 P07 消费
            record.setStatuteStatus(RetrievalHitLifecycle.SNAPSHOT_FROZEN.name());
        }
        if (closure.frozenCases().isEmpty()) {
            record.setCaseStatus(RetrievalHitLifecycle.NO_ANALOGOUS_CASE.name());
        } else {
            record.setCaseStatus("CASE_HITS_RESOLVED");
        }
        record.setUnresolvedReasons(new ArrayList<>(closure.unresolvedReasons()));
        record.setUsedBy(new ArrayList<>(closure.usedBy()));
        List<String> hitIds = new ArrayList<>();
        for (DocumentPanelItem s : closure.frozenStatutes()) {
            if (s != null && StringUtils.hasText(s.getRetrievalHitId())) {
                hitIds.add(s.getRetrievalHitId());
            }
        }
        for (DocumentPanelItem c : closure.frozenCases()) {
            if (c != null && StringUtils.hasText(c.getRetrievalHitId())) {
                hitIds.add(c.getRetrievalHitId());
            }
        }
        record.setCandidateHitIds(hitIds);
        if (closure.frozenStatutes().isEmpty() && closure.frozenCases().isEmpty()) {
            record.setLifecycleStatus(RetrievalClosureStatus.NO_ANALOGOUS_CASE.equals(closure.status())
                    ? RetrievalHitLifecycle.NO_ANALOGOUS_CASE.name()
                    : RetrievalHitLifecycle.NO_CITABLE_LAW.name());
        } else {
            record.setLifecycleStatus(RetrievalHitLifecycle.SNAPSHOT_FROZEN.name());
        }
        return record;
    }

    private static List<DocumentPanelItem> freezeStatutes(List<DocumentPanelItem> raw) {
        List<DocumentPanelItem> verified = LawApplyHitFilter.filterVerifiedStatutes(raw);
        List<DocumentPanelItem> out = new ArrayList<>();
        for (DocumentPanelItem item : verified) {
            if (item == null) {
                continue;
            }
            // lawId：优先 retrievalHitId；否则 name+article 组合键必须可解析
            String lawId = StringUtils.hasText(item.getRetrievalHitId())
                    ? item.getRetrievalHitId().trim()
                    : (safe(item.getName()) + "#" + safe(item.getArticleNo()));
            if (!StringUtils.hasText(item.getName()) || !StringUtils.hasText(item.getArticleNo())) {
                continue;
            }
            if (!StringUtils.hasText(item.getRetrievalHitId())) {
                item.setRetrievalHitId(lawId);
            }
            out.add(item);
        }
        return out;
    }

    private static List<DocumentPanelItem> freezeCases(List<DocumentPanelItem> raw) {
        List<DocumentPanelItem> verified = LawApplyHitFilter.filterCases(raw);
        List<DocumentPanelItem> out = new ArrayList<>();
        for (DocumentPanelItem item : verified) {
            if (item == null || !StringUtils.hasText(item.getCaseNo())) {
                continue;
            }
            if (!StringUtils.hasText(item.getRetrievalHitId())) {
                item.setRetrievalHitId("case:" + item.getCaseNo().trim());
            }
            out.add(item);
        }
        return out;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
