package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.consult.framework.runtime.quality.EligibilityDecision;
import com.moonligh.consult.framework.runtime.quality.EligibilityPolicy;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 把 P11 PublishEligibilityPolicy 结果投影为平台 EligibilityDecision。
 * 平台不得反向决定 publishable；Gold / AI Judge 分数不得传入。
 */
@Component
public class CaseAnalysisEligibilityPolicy implements EligibilityPolicy<PublishEligibilityPolicy.Decision> {

    @Override
    public EligibilityDecision evaluate(PublishEligibilityPolicy.Decision context, List<QualityFinding> findings) {
        if (context == null) {
            return EligibilityDecision.block("BLOCKED_GUARD");
        }
        if (context.publishable()) {
            return EligibilityDecision.allow(context.publishStatus());
        }
        return EligibilityDecision.block(context.blockedCode());
    }
}
