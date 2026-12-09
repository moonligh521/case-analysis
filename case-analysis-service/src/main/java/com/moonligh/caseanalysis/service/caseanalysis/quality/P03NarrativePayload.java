package com.moonligh.caseanalysis.service.caseanalysis.quality;

public record P03NarrativePayload(
        String payload,
        String inputHash,
        int factCount,
        boolean supplementRequired,
        String supplementPayload) {}
