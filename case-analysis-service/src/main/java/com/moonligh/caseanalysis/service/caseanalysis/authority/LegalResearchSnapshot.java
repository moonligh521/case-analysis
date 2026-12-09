package com.moonligh.caseanalysis.service.caseanalysis.authority;

import java.time.Instant;
import java.util.List;

/** 不可变法源研究快照；P04/P05 只读。 */
public record LegalResearchSnapshot(
        String snapshotId,
        String sessionId,
        String organizeVersion,
        String ruleCatalogVersion,
        List<ResolvedIssueRule> resolvedRules,
        List<AuthorityCitation> citations,
        List<ResearchGap> researchGaps,
        Instant createdAt,
        long localMatchMs,
        int onlineMcpCalls) {}
