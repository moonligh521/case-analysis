package com.moonligh.caseanalysis.service.caseanalysis.authority;

public record ResearchGap(
        String gapCode,
        String message,
        boolean specialResearchRequired) {}
