package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.quality.RetrievalHitIdAssigner;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/** 精确取条或异步 repair 成功后，只回写对应 planId 的闭环，禁止把全会话标成已核验。 */
public final class StatuteResolutionClosureUpdater {

    private StatuteResolutionClosureUpdater() {}

    public static void refresh(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return;
        }
        RetrievalHitIdAssigner.assignStatutes(doc.getStatuteHits(), doc.getRetrievalRunId());
        if (doc.getRetrievalClosures() == null || doc.getStatuteResolutionTasks() == null) {
            return;
        }
        Map<String, List<StatuteResolutionTask>> byPlan = new LinkedHashMap<>();
        for (StatuteResolutionTask task : doc.getStatuteResolutionTasks()) {
            if (task == null || !StringUtils.hasText(task.getPlanId())) {
                continue;
            }
            byPlan.computeIfAbsent(task.getPlanId(), k -> new ArrayList<>()).add(task);
        }
        for (RetrievalClosureRecord closure : doc.getRetrievalClosures()) {
            if (closure == null || !StringUtils.hasText(closure.getPlanId())) {
                continue;
            }
            List<StatuteResolutionTask> tasks = byPlan.getOrDefault(closure.getPlanId(), List.of());
            if (tasks.isEmpty()) {
                continue;
            }
            int resolved = 0;
            boolean technical = false;
            boolean pending = false;
            List<String> reasons = closure.getUnresolvedReasons() == null
                    ? new ArrayList<>() : new ArrayList<>(closure.getUnresolvedReasons());
            for (StatuteResolutionTask task : tasks) {
                if ("CITABLE_FOR_P07".equals(task.getState())
                        || "SNAPSHOT_FROZEN".equals(task.getState())
                        || "EXACT_ARTICLE_RESOLVED".equals(task.getState())) {
                    resolved++;
                    String hitId = matchingHitId(doc.getStatuteHits(), task);
                    if (StringUtils.hasText(hitId)) {
                        if (closure.getCandidateHitIds() == null) {
                            closure.setCandidateHitIds(new ArrayList<>());
                        }
                        if (!closure.getCandidateHitIds().contains(hitId)) {
                            closure.getCandidateHitIds().add(hitId);
                        }
                    }
                } else if ("TECHNICAL_FAILED".equals(task.getState())) {
                    technical = true;
                    addReason(reasons, task);
                } else if ("RETRY_PENDING".equals(task.getState())
                        || "CANDIDATE".equals(task.getState())
                        || "CONTENT_RESOLVED".equals(task.getState())
                        || "AUTHORITY_VALIDATED".equals(task.getState())
                        || "ISSUE_RELEVANCE_VALIDATED".equals(task.getState())
                        || "EXACT_ARTICLE_PENDING".equals(task.getState())
                        || "ARTICLE_NUMBER_MISSING".equals(task.getState())
                        || "LAW_SOURCE_NORMALIZING".equals(task.getState())
                        || "RETRIEVAL_GAP".equals(task.getState())) {
                    pending = true;
                    addReason(reasons, task);
                } else if ("REJECTED".equals(task.getState()) || "BUSINESS_UNRESOLVED".equals(task.getState())
                        || "MANUAL_REQUIRED".equals(task.getState())) {
                    addReason(reasons, task);
                }
            }
            if (resolved > 0 && !pending && !technical) {
                closure.setVerifiedArticles(Math.max(closure.getVerifiedArticles(), resolved));
                closure.setStatuteStatus("SNAPSHOT_FROZEN");
                closure.setLifecycleStatus("SNAPSHOT_FROZEN");
                reasons.removeIf(r -> r != null && (r.startsWith("NO_VERIFIED_ARTICLE")
                        || r.startsWith("NO_ARTICLE_NUMBER")
                        || r.startsWith("ARTICLE_CONTENT_EMPTY")
                        || r.startsWith("EXACT_LOOKUP_EMPTY")
                        || r.startsWith("NO_CITABLE")));
            } else if (resolved > 0 && (pending || technical)) {
                // 部分命中但尚有取条缺口：不得同时标可引用
                closure.setVerifiedArticles(Math.max(closure.getVerifiedArticles(), resolved));
                closure.setStatuteStatus("ARTICLE_UNRESOLVED");
                closure.setLifecycleStatus("VERIFIED_CONTENT");
                addReasonOnce(reasons, "PARTIAL_RESOLVED: 存在可验证候选但仍有取条缺口，禁止写 SNAPSHOT_FROZEN");
            } else if (technical) {
                closure.setStatuteStatus("ARTICLE_UNRESOLVED");
            } else if (pending) {
                closure.setStatuteStatus("ARTICLE_UNRESOLVED");
            } else if (tasks.stream().allMatch(t -> "BUSINESS_UNRESOLVED".equals(t.getState())
                    || "RETRIEVAL_GAP".equals(t.getState()))) {
                closure.setStatuteStatus("NO_CITABLE_LAW");
                closure.setLifecycleStatus("NO_CITABLE_LAW");
            } else if (tasks.stream().allMatch(t -> "BUSINESS_UNRESOLVED".equals(t.getState()))) {
                closure.setStatuteStatus("ARTICLE_UNRESOLVED");
            }
            closure.setUnresolvedReasons(reasons);
        }
    }

    private static void addReason(List<String> reasons, StatuteResolutionTask task) {
        if (task.getLastErrorCode() == null) {
            return;
        }
        String line = task.getLastErrorCode() + ":" + task.getState();
        if (!reasons.contains(line) && reasons.stream().noneMatch(r -> r != null && r.startsWith(task.getLastErrorCode()))) {
            reasons.add(line);
        }
    }

    private static void addReasonOnce(List<String> reasons, String line) {
        if (reasons == null || !StringUtils.hasText(line)) {
            return;
        }
        if (reasons.stream().noneMatch(line::equals)) {
            reasons.add(line);
        }
    }

    private static String matchingHitId(List<DocumentPanelItem> hits, StatuteResolutionTask task) {
        if (hits == null || task == null) {
            return task == null ? null : task.getCandidateHitId();
        }
        for (DocumentPanelItem item : hits) {
            if (item == null) {
                continue;
            }
            boolean titleOk = !StringUtils.hasText(task.getLawName())
                    || StatuteCandidateNormalizer.titlesMatch(task.getLawName(), item.getName());
            boolean articleOk = !StringUtils.hasText(task.getArticleNo())
                    || StatuteCandidateNormalizer.articlesMatch(task.getArticleNo(), item.getArticleNo());
            if (titleOk && articleOk && StringUtils.hasText(item.getRetrievalHitId())) {
                return item.getRetrievalHitId();
            }
        }
        return task.getCandidateHitId();
    }
}
