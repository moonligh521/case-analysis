package com.moonligh.caseanalysis.service.caseanalysis.authority.sync;

import java.util.List;

/** 法源目录拉取适配器；仅后台同步使用，不得进入用户同步链路。 */
public interface AuthoritySourceAdapter {

    List<AuthorityCatalogCandidate> fetchCandidates();

    record AuthorityCatalogCandidate(
            String authorityId,
            String authorityName,
            String articleNo,
            String articleText,
            String sourceUrl) {}
}
