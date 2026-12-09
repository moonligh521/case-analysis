package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.Set;

/** Stable EvidenceSnapshot vocabulary emitted by production projectors. */
public enum CanonicalEvidenceType {
    ATTACHMENT,
    FACT,
    STATUTE,
    CASE;

    public String code() {
        return name();
    }

    public static Set<String> producedTypes() {
        return java.util.Arrays.stream(values()).map(CanonicalEvidenceType::code)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}
