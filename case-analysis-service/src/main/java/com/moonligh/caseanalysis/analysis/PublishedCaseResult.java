package com.moonligh.caseanalysis.analysis;

import java.util.List;

/** 已发布、只读的案情成果。draft 经 SPI 读取，不得改写。 */
public record PublishedCaseResult(
        String tenantId,
        String matterId,
        String sessionId,
        int version,
        String causeOfAction,
        CaseTypeProfile profile,
        String guardStatus,
        String summary,
        List<PublishedFactProjection> facts,
        List<String> claims,
        List<PublishedAuthorityProjection> authorities) {

    public PublishedCaseResult {
        tenantId = tenantId == null ? "" : tenantId;
        matterId = matterId == null ? "" : matterId;
        facts = facts == null ? List.of() : List.copyOf(facts);
        claims = claims == null ? List.of() : List.copyOf(claims);
        authorities = authorities == null ? List.of() : List.copyOf(authorities);
    }

    public PublishedCaseResult(
            String sessionId,
            int version,
            String causeOfAction,
            CaseTypeProfile profile,
            String guardStatus,
            String summary) {
        this("", "", sessionId, version, causeOfAction, profile, guardStatus, summary, List.of(), List.of(), List.of());
    }

    public boolean blocked() {
        return P11FailClosedPolicy.isBlocked(guardStatus);
    }

    public boolean publishableForDraft() {
        return !blocked()
                && ("PASSED".equals(guardStatus)
                        || "PASSED_WITH_WARNINGS".equals(guardStatus)
                        || "PUBLISHED".equals(guardStatus)
                        || "PUBLISHABLE".equals(guardStatus));
    }
}
