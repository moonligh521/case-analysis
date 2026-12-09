package com.moonligh.caseanalysis.service.caseanalysis.authority.review;

import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCatalogStore;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ContractIssueRuleCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalAuthorityCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.sync.AuthoritySourceAdapter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

/**
 * 法源核验与发布：候选入 staging → 人工审批/驳回 → 发布新 catalog_version → 热加载。
 * 未核验不得进入 A_PRIMARY；发布后才切换运行时目录。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class AuthorityReviewService {

    private final AuthorityCatalogStore store;
    private final LegalAuthorityCatalog authorityCatalog;
    private final ContractIssueRuleCatalog ruleCatalog;

    public int reviewAndStage(List<AuthoritySourceAdapter.AuthorityCatalogCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        int staged = 0;
        for (AuthoritySourceAdapter.AuthorityCatalogCandidate c : candidates) {
            if (c == null || !StringUtils.hasText(c.authorityName()) || !StringUtils.hasText(c.articleNo())) {
                continue;
            }
            String authorityId = StringUtils.hasText(c.authorityId())
                    ? c.authorityId()
                    : ("STAGED_" + Math.abs(c.authorityName().hashCode()));
            store.stageCandidate(
                    authorityId,
                    c.authorityName(),
                    c.articleNo(),
                    c.articleText() == null ? "" : c.articleText(),
                    c.authorityName() + c.articleNo(),
                    "B_SUPPORTING",
                    c.sourceUrl());
            staged++;
        }
        log.info("AuthorityReviewService staged for review count={}", staged);
        return staged;
    }

    public List<Map<String, Object>> listStaging(String status) {
        return store.listStaging(status);
    }

    public Map<String, Object> approveStaging(long stagingId, String note) {
        return approveStaging(stagingId, note, false);
    }

    public Map<String, Object> approveStaging(long stagingId, String note, boolean allowPrimary) {
        int n = store.approveStaging(stagingId, note, allowPrimary);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("stagingId", stagingId);
        res.put("updated", n);
        res.put("allowPrimary", allowPrimary);
        res.put("status", n > 0 ? "APPROVED" : "NOOP");
        if (allowPrimary && n > 0) {
            res.put("proposedLevel", "A_PRIMARY");
            res.put("marker", AuthorityCatalogStore.ALLOW_A_PRIMARY_MARKER);
        }
        return res;
    }

    public Map<String, Object> rejectStaging(long stagingId, String note) {
        int n = store.rejectStaging(stagingId, note);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("stagingId", stagingId);
        res.put("updated", n);
        res.put("status", n > 0 ? "REJECTED" : "NOOP");
        return res;
    }

    /** 发布新版本；事务提交后再热加载，避免失败后运行时已切到半发布状态。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> publishApproved(String publisher, String note) {
        String version = "pub-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int published = store.publishApprovedToVersion(
                version,
                StringUtils.hasText(publisher) ? publisher : "system",
                StringUtils.hasText(note) ? note : "publish approved staging");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    authorityCatalog.reload();
                    ruleCatalog.reload();
                }
            });
        } else {
            authorityCatalog.reload();
            ruleCatalog.reload();
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("requestedVersion", version);
        res.put("catalogVersion", store.findPublishedVersion().orElse(authorityCatalog.catalogVersion()));
        res.put("stagedPublished", published);
        res.put("articleCount", authorityCatalog.all().size());
        res.put("ruleCount", ruleCatalog.all().size());
        res.put("note", "runtime reload scheduled after commit");
        return res;
    }

    public Map<String, Object> reloadRuntime() {
        authorityCatalog.reload();
        ruleCatalog.reload();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("catalogVersion", authorityCatalog.catalogVersion());
        res.put("authoritySource", authorityCatalog.source());
        res.put("ruleSource", ruleCatalog.source());
        res.put("articleCount", authorityCatalog.all().size());
        res.put("ruleCount", ruleCatalog.all().size());
        return res;
    }
}
