package com.moonligh.caseanalysis.service.caseanalysis.quality;

import org.springframework.stereotype.Component;

@Component
public class P09QualityEvaluator extends EvidenceGroundedResultQualityEvaluator {
    @Override
    public String nodeCode() {
        return "P09";
    }
}
