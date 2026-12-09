package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;

/** 可参与冲突比较的规范化事实视图。 */
public record ConflictComparableFact(
        String contractKey,
        String partyKey,
        String subjectKey,
        String factField,
        String normalizedValue,
        String temporalScope,
        EvidenceAnchor anchor,
        com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact source) {}
