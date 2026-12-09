package com.moonligh.caseanalysis.service.caseanalysis.authority.sync;

import com.moonligh.caseanalysis.service.caseanalysis.authority.review.AuthorityReviewService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 后台法源目录同步。MCP 只在此任务中使用；失败不影响已发布目录与已冻结快照。
 */
@Log4j2
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "legal-ai.p04", name = "authority-catalog-sync-enabled", havingValue = "true")
public class AuthorityCatalogSyncJob {

    private final AuthoritySourceAdapter sourceAdapter;
    private final AuthorityReviewService reviewService;

    @Scheduled(cron = "${legal-ai.p04.authority-catalog-sync-cron:0 30 3 * * *}")
    public int sync() {
        try {
            List<AuthoritySourceAdapter.AuthorityCatalogCandidate> candidates = sourceAdapter.fetchCandidates();
            int published = reviewService.reviewAndStage(candidates);
            log.info("AuthorityCatalogSyncJob staged={} candidates={}", published, candidates.size());
            return published;
        } catch (Exception e) {
            log.warn("AuthorityCatalogSyncJob failed (published catalog untouched): {}", e.getMessage());
            return 0;
        }
    }
}
