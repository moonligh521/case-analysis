package com.moonligh.caseanalysis.service.caseanalysis.authority;

public record AuthorityCitation(
        String authorityId,
        String articleId,
        String authorityName,
        String articleNo,
        String citationText,
        String articleText,
        AuthorityLevel level,
        String versionHash,
        String effectiveStatus) {

    public AuthorityCitation(
            String authorityId,
            String articleId,
            String authorityName,
            String articleNo,
            String citationText,
            String articleText,
            AuthorityLevel level,
            String versionHash) {
        this(authorityId, articleId, authorityName, articleNo, citationText, articleText, level, versionHash, null);
    }
}
