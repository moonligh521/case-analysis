package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewPort;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewTask;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecisionType;
import com.moonligh.consult.framework.runtime.evaluation.ReviewTaskCommand;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/**
 * 案情人工审核：质量抽检与发布包审批。律师确认事实仍是四步业务动作，不走本适配器。
 */
@Log4j2
public class CaseAnalysisHumanReviewAdapter {

    private final HumanReviewPort reviews;
    private final boolean writeEnabled;

    public CaseAnalysisHumanReviewAdapter(HumanReviewPort reviews, boolean writeEnabled) {
        this.reviews = reviews;
        this.writeEnabled = writeEnabled && reviews != null;
    }

    public HumanReviewTask createQualitySample(String sessionId, String runId, String objectRef, String hash) {
        return create(sessionId, runId, ReviewDecisionType.QUALITY_SAMPLE, objectRef, hash);
    }

    public HumanReviewTask createReleaseApproval(String sessionId, String runId, String objectRef, String hash) {
        return create(sessionId, runId, ReviewDecisionType.RELEASE_APPROVAL, objectRef, hash);
    }

    private HumanReviewTask create(
            String sessionId, String runId, ReviewDecisionType type, String objectRef, String hash) {
        if (!writeEnabled || !StringUtils.hasText(sessionId)) {
            return null;
        }
        try {
            return reviews.create(new ReviewTaskCommand(
                    new AggregateRef(AggregateTypes.CASE_ANALYSIS, sessionId, "demo-tenant", null),
                    runId,
                    type,
                    objectRef,
                    hash,
                    null));
        } catch (RuntimeException observationFailure) {
            log.warn("platform human-review dual-write failed sessionId={}: {}",
                    sessionId, observationFailure.getMessage());
            return null;
        }
    }
}
