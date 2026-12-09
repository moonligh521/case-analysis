package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class LegalResearchSnapshotFactory {

    private final ContractIssueRuleCatalog ruleCatalog;
    private final LegalAuthorityCatalog authorityCatalog;

    public LegalResearchSnapshot create(
            String sessionId, String organizeVersion, ContractIssueProfile profile) {
        long start = System.nanoTime();
        List<ContractIssueRule> matched = ruleCatalog.match(profile);
        List<ResolvedIssueRule> resolved = new ArrayList<>();
        Map<String, AuthorityCitation> citations = new LinkedHashMap<>();
        List<ResearchGap> gaps = new ArrayList<>();

        for (ContractIssueRule rule : matched) {
            List<AuthorityCitation> ruleCitations = new ArrayList<>();
            int primary = 0;
            for (String articleId : rule.authorityArticleIds()) {
                LegalAuthorityArticle article = authorityCatalog.get(articleId);
                if (article == null) {
                    gaps.add(new ResearchGap(
                            "MISSING_ARTICLE:" + articleId, "目录缺少条文 " + articleId, false));
                    continue;
                }
                if (article.level() == AuthorityLevel.A_PRIMARY) {
                    primary++;
                    if (primary > 2) {
                        continue;
                    }
                }
                AuthorityCitation citation = toCitation(article);
                ruleCitations.add(citation);
                citations.putIfAbsent(citation.articleId(), citation);
            }
            resolved.add(new ResolvedIssueRule(
                    rule.issueType(),
                    rule.ruleId(),
                    rule.requiredEvidence(),
                    ruleCitations,
                    rule.conclusionGuards()));
        }

        if (profile != null && profile.specialResearchRequired()) {
            gaps.add(new ResearchGap(
                    "SPECIAL_RESEARCH", "需补充专项法源研究（非普通合同争点）", true));
        }
        if (resolved.isEmpty()) {
            gaps.add(new ResearchGap("NO_RULE_MATCH", "未命中合同争点规则，保留事实与补证清单", false));
        }

        long ms = (System.nanoTime() - start) / 1_000_000L;
        return new LegalResearchSnapshot(
                UUID.randomUUID().toString().replace("-", ""),
                sessionId,
                StringUtils.hasText(organizeVersion) ? organizeVersion : "0",
                ruleCatalog.catalogVersion() + "|" + authorityCatalog.catalogVersion(),
                resolved,
                new ArrayList<>(citations.values()),
                gaps,
                Instant.now(),
                ms,
                0);
    }

    private static AuthorityCitation toCitation(LegalAuthorityArticle article) {
        return new AuthorityCitation(
                article.authorityId(),
                article.articleId(),
                article.authorityName(),
                article.articleNo(),
                article.citationText(),
                article.articleText(),
                article.level(),
                article.versionHash(),
                article.effectiveStatus());
    }
}
