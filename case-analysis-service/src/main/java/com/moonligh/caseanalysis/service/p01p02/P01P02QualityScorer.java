package com.moonligh.caseanalysis.service.p01p02;

import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

/**
 * P01/P02 AI 处理质量分。材料证据完整度只展示，不参与通过判定。
 */
public class P01P02QualityScorer {

    @Builder
    public record EvalSample(
            double fieldF1,
            double locatorAccuracy,
            double calibrationScore,
            double riskF1,
            double stateMachineScore,
            int highConfidenceErrors,
            int factUpgradeErrors,
            double materialCompleteness) {}

    public record ScoreCard(
            int aiQualityScore,
            int materialCompletenessScore,
            boolean passed,
            List<String> hardDefects) {}

    public ScoreCard score(EvalSample sample) {
        List<String> defects = new ArrayList<>();
        double raw = sample.fieldF1() * 35
                + sample.locatorAccuracy() * 20
                + sample.calibrationScore() * 20
                + sample.riskF1() * 15
                + sample.stateMachineScore() * 10;
        int score = (int) Math.round(raw);
        if (sample.highConfidenceErrors() > 0) {
            defects.add("HIGH_CONFIDENCE_ERROR");
            score = Math.min(score, 70);
        }
        if (sample.factUpgradeErrors() > 0) {
            defects.add("FACT_UPGRADE");
            score = Math.min(score, 70);
        }
        int completeness = (int) Math.round(Math.max(0, Math.min(1, sample.materialCompleteness())) * 100);
        return new ScoreCard(score, completeness, score >= 85 && defects.isEmpty(), defects);
    }
}
