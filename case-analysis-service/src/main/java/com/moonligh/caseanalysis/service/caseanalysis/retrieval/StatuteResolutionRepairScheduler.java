package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 会话级法规 RETRY_PENDING 异步 repair：退避调度、幂等键、独立终态。 */
@Log4j2
@Component
@RequiredArgsConstructor
public class StatuteResolutionRepairScheduler {

    private final CaseAnalysisSessionRepository repository;
    private final StatuteResolutionTaskRunner taskRunner;

    public void enqueuePending(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getStatuteResolutionTasks() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (StatuteResolutionTask task : doc.getStatuteResolutionTasks()) {
            if (task == null || !"RETRY_PENDING".equals(task.getState())) {
                continue;
            }
            if (task.getNextRetryAt() == null) {
                long backoff = task.getBackoffMs() == null ? StatuteResolutionPolicy.BASE_BACKOFF_MS : task.getBackoffMs();
                task.setBackoffMs(backoff);
                task.setNextRetryAt(now.plus(java.time.Duration.ofMillis(backoff)));
            }
            if (!StringUtils.hasText(task.getIdempotencyKey())) {
                task.setIdempotencyKey(StatuteCandidateNormalizer.idempotencyKey(
                        task.getRetrievalRunId(), task.getLawName(), task.getArticleNo(), task.getPlanId()));
            }
        }
    }

    @Scheduled(fixedDelayString = "${legal-ai.case-analysis.statute-repair-delay-ms:15000}")
    public int repairDueTasks() {
        int repaired = 0;
        List<CaseAnalysisSessionDocument> sessions;
        try {
            sessions = repository.list(50);
        } catch (Exception e) {
            log.debug("法规 repair 扫描跳过: {}", e.getMessage());
            return 0;
        }
        for (CaseAnalysisSessionDocument doc : sessions) {
            if (doc == null || !hasDueRetry(doc)) {
                continue;
            }
            // 根治路径已冻结法源快照：目录维护不得改写用户展示结论
            if (doc.getLegalResearchSnapshot() != null) {
                continue;
            }
            try {
                taskRunner.runPending(doc, true);
                StatuteResolutionClosureUpdater.refresh(doc);
                repository.update(doc);
                repaired++;
            } catch (Exception e) {
                log.warn("法规异步 repair 失败 sessionId={}: {}", doc.getSessionId(), e.getMessage());
            }
        }
        return repaired;
    }

    static boolean hasDueRetry(CaseAnalysisSessionDocument doc) {
        if (doc.getStatuteResolutionTasks() == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        return doc.getStatuteResolutionTasks().stream()
                .anyMatch(t -> t != null && "RETRY_PENDING".equals(t.getState())
                        && StatuteResolutionPolicy.isRunnable(t, now));
    }

}
