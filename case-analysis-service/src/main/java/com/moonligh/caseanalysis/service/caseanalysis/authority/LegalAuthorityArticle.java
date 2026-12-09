package com.moonligh.caseanalysis.service.caseanalysis.authority;

public record LegalAuthorityArticle(
        String articleId,
        String authorityId,
        String authorityName,
        String articleNo,
        String articleText,
        String citationText,
        AuthorityLevel level,
        String effectiveStatus,
        String versionHash) {}
