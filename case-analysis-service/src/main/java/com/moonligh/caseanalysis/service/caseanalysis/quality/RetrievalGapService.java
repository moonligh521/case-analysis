package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P07 无可引用法源时创建独立补检任务，而非让模型猜测法条。 */
@Component
public class RetrievalGapService {
    public void ensure(CaseAnalysisSessionDocument doc) {
        if (doc == null) return;
        if (doc.getStatuteResolutionTasks() == null) doc.setStatuteResolutionTasks(new ArrayList<>());
        String run = StringUtils.hasText(doc.getRetrievalRunId()) ? doc.getRetrievalRunId() : "pending";
        for (CaseDisputeItem dispute : doc.getDisputes() == null ? java.util.List.<CaseDisputeItem>of() : doc.getDisputes()) {
            if (dispute == null) continue;
            String issueId = StringUtils.hasText(dispute.getId()) ? dispute.getId() : dispute.getTitle();
            boolean exists = doc.getStatuteResolutionTasks().stream().anyMatch(task -> task != null
                    && "RETRIEVAL_GAP".equals(task.getState()) && issueId.equals(task.getIssueId())
                    && run.equals(task.getRetrievalRunId()));
            if (exists) continue;
            StatuteResolutionTask task = new StatuteResolutionTask();
            task.setTaskId("gap-" + UUID.randomUUID().toString().replace("-", ""));
            task.setRetrievalRunId(run); task.setIssueId(issueId); task.setIssueTitle(dispute.getTitle());
            task.setStatuteQuery(StringUtils.hasText(dispute.getRetrievalQuery()) ? dispute.getRetrievalQuery() : dispute.getTitle());
            task.setState("RETRIEVAL_GAP"); task.setAttempt(0); task.setMaxAttempts(3);
            task.setLastErrorCode("NO_CITABLE_STATUTE"); task.setCreatedAt(LocalDateTime.now()); task.setUpdatedAt(LocalDateTime.now());
            task.setIdempotencyKey(run + ":RETRIEVAL_GAP:" + issueId);
            doc.getStatuteResolutionTasks().add(task);
        }
    }
}
