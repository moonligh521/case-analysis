package com.moonligh.caseanalysis.service.p01p02;

import java.util.ArrayList;
import java.util.List;

public record MaterialPageQuality(
        String attachmentId,
        int pageNo,
        PageUsability usability,
        double readabilityScore,
        Double ocrConfidence,
        List<String> qualityFlags,
        int textBlockCount,
        String reviewPriority,
        String sourceHash,
        boolean blocksAnalysis) {

    public MaterialPageQuality {
        qualityFlags = qualityFlags == null ? List.of() : List.copyOf(qualityFlags);
        blocksAnalysis = false;
    }

    public static MaterialPageQuality of(
            String attachmentId,
            int pageNo,
            PageUsability usability,
            double readabilityScore,
            Double ocrConfidence,
            List<String> flags,
            int textBlockCount,
            String reviewPriority,
            String sourceHash) {
        return new MaterialPageQuality(
                attachmentId,
                pageNo,
                usability,
                readabilityScore,
                ocrConfidence,
                flags == null ? new ArrayList<>() : flags,
                textBlockCount,
                reviewPriority,
                sourceHash,
                false);
    }
}
