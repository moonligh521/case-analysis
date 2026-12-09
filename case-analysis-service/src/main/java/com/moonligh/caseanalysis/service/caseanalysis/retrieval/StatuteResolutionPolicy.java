package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import java.time.LocalDateTime;

/** 法规候选补全状态迁移与退避。 */
public final class StatuteResolutionPolicy {

    public static final int DEFAULT_MAX_ATTEMPTS = 3;
    public static final long BASE_BACKOFF_MS = 15_000L;

    private StatuteResolutionPolicy() {}

    public static boolean isRunnable(StatuteResolutionTask task, LocalDateTime now) {
        if (task == null) return false;
        StatuteResolutionTaskRunner.migrateLegacyState(task);
        String state = task.getState();
        if (!"CANDIDATE".equals(state)
                && !"CONTENT_RESOLVED".equals(state)
                && !"AUTHORITY_VALIDATED".equals(state)
                && !"ISSUE_RELEVANCE_VALIDATED".equals(state)
                && !"RETRIEVAL_GAP".equals(state)
                && !"RETRY_PENDING".equals(state)
                && !"EXACT_ARTICLE_RESOLVED".equals(state)
                && !"EXACT_ARTICLE_PENDING".equals(state)
                && !"LAW_SOURCE_NORMALIZING".equals(state)
                && !"ARTICLE_NUMBER_MISSING".equals(state)) {
            return false;
        }
        if ("CITABLE_FOR_P07".equals(state)
                || "SNAPSHOT_FROZEN".equals(state)
                || "MANUAL_REQUIRED".equals(state)
                || "REJECTED".equals(state) || "TECHNICAL_FAILED".equals(state)) {
            return false;
        }
        int attempt = task.getAttempt() == null ? 0 : task.getAttempt();
        int max = task.getMaxAttempts() == null ? DEFAULT_MAX_ATTEMPTS : task.getMaxAttempts();
        if (attempt >= max && !"CONTENT_RESOLVED".equals(state) && !"AUTHORITY_VALIDATED".equals(state)) {
            return false;
        }
        if (task.getNextRetryAt() != null && now != null && now.isBefore(task.getNextRetryAt())) {
            return false;
        }
        return true;
    }

    public static void markRetry(StatuteResolutionTask task, String errorCode, LocalDateTime now) {
        int attempt = task.getAttempt() == null ? 0 : task.getAttempt();
        int max = task.getMaxAttempts() == null ? DEFAULT_MAX_ATTEMPTS : task.getMaxAttempts();
        task.setLastErrorCode(errorCode);
        task.setUpdatedAt(now);
        if (attempt >= max) {
            if ("RETRIEVAL_GAP".equals(task.getState()) || "LAW_LIST_EMPTY".equals(errorCode)
                    || "NO_ARTICLE_NUMBER".equals(errorCode) || "EXACT_LOOKUP_EMPTY".equals(errorCode)) {
                task.setState("MANUAL_REQUIRED");
                task.setCitationState("MANUAL_REQUIRED");
            } else {
                task.setState(technical(errorCode) ? "TECHNICAL_FAILED" : "REJECTED");
                task.setCitationState(technical(errorCode) ? "TECHNICAL_FAILED" : "REJECTED");
            }
            task.setNextRetryAt(null);
            return;
        }
        task.setState("RETRY_PENDING");
        task.setCitationState("RETRY_PENDING");
        long backoff = BASE_BACKOFF_MS * (1L << Math.max(0, attempt - 1));
        task.setBackoffMs(backoff);
        task.setNextRetryAt(now == null
                ? LocalDateTime.now().plus(java.time.Duration.ofMillis(backoff))
                : now.plus(java.time.Duration.ofMillis(backoff)));
    }

    public static boolean technical(String errorCode) {
        return "EXACT_LOOKUP_TIMEOUT".equals(errorCode);
    }
}
