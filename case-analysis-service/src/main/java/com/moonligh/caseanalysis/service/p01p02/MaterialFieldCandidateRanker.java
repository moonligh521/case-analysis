package com.moonligh.caseanalysis.service.p01p02;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 人工修正 > 人工确认 > 高置信原文 > 低置信 OCR；禁止静默覆盖。 */
public final class MaterialFieldCandidateRanker {

    private MaterialFieldCandidateRanker() {}

    public static List<MaterialFieldCandidate> rank(List<MaterialFieldCandidate> candidates) {
        List<MaterialFieldCandidate> out = new ArrayList<>(candidates == null ? List.of() : candidates);
        out.sort(Comparator
                .comparingInt(MaterialFieldCandidateRanker::statusRank)
                .thenComparing(c -> c.getConfidence() == null ? 0d : c.getConfidence(), Comparator.reverseOrder()));
        return out;
    }

    private static int statusRank(MaterialFieldCandidate c) {
        if (c == null || c.getCandidateStatus() == null) {
            return 4;
        }
        return switch (c.getCandidateStatus()) {
            case USER_CORRECTED -> 0;
            case FIELD_CONFIRMED -> 1;
            case CANDIDATE -> 2;
            case PENDING_VERIFY -> 3;
            case REJECTED -> 5;
        };
    }
}
