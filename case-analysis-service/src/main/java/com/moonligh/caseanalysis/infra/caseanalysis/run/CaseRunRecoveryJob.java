package com.moonligh.caseanalysis.infra.caseanalysis.run;

import com.moonligh.caseanalysis.analysis.CaseRunScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 回收超过租约未心跳的节点运行，标记 FAILED_STALE。 */
@Component
public class CaseRunRecoveryJob {

    private final CaseRunScheduler scheduler;

    public CaseRunRecoveryJob(CaseRunScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Scheduled(fixedDelayString = "${legal-ai.case-analysis.run.recover-delay-ms:60000}")
    public int recoverExpiredRuns() {
        return scheduler.recoverExpiredRuns();
    }
}
