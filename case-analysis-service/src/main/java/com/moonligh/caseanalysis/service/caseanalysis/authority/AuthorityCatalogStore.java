package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 法源/规则目录持久化：仅读写已发布版本；staging 供审核，不直接进运行时。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class AuthorityCatalogStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public Optional<String> findPublishedVersion() {
        try {
            List<String> rows = jdbc.query(
                    """
                    SELECT catalog_version FROM legal_authority_release
                    WHERE status='PUBLISHED'
                    ORDER BY published_at DESC, catalog_version DESC
                    LIMIT 1
                    """,
                    (rs, i) -> rs.getString(1));
            return rows.isEmpty() ? Optional.empty() : Optional.ofNullable(rows.get(0));
        } catch (DataAccessException e) {
            log.debug("legal_authority_release 不可用: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public List<LegalAuthorityArticle> loadPublishedArticles(String catalogVersion) {
        try {
            return jdbc.query(
                    """
                    SELECT article_id, authority_id, article_no, article_text, citation_text,
                           authority_level, effective_status, version_hash
                    FROM legal_authority_article
                    WHERE catalog_version=? AND review_status='PUBLISHED'
                    ORDER BY article_id
                    """,
                    (rs, i) -> new LegalAuthorityArticle(
                            rs.getString("article_id"),
                            rs.getString("authority_id"),
                            lookupAuthorityName(catalogVersion, rs.getString("authority_id")),
                            rs.getString("article_no"),
                            rs.getString("article_text"),
                            rs.getString("citation_text"),
                            AuthorityLevel.valueOf(rs.getString("authority_level")),
                            rs.getString("effective_status"),
                            rs.getString("version_hash")),
                    catalogVersion);
        } catch (DataAccessException e) {
            log.warn("loadPublishedArticles failed: {}", e.getMessage());
            return List.of();
        }
    }

    public List<ContractIssueRule> loadPublishedRules(String catalogVersion) {
        try {
            return jdbc.query(
                    """
                    SELECT rule_id, contract_type, issue_type, required_evidence, authority_refs,
                           conclusion_guard, rule_version, enabled
                    FROM contract_issue_rule
                    WHERE catalog_version=? AND enabled=1
                    ORDER BY rule_id
                    """,
                    (rs, i) -> new ContractIssueRule(
                            rs.getString("rule_id"),
                            rs.getString("contract_type"),
                            ContractIssueType.valueOf(rs.getString("issue_type")),
                            readJsonStringList(rs.getString("required_evidence")),
                            readJsonStringList(rs.getString("authority_refs")),
                            readJsonStringList(rs.getString("conclusion_guard")),
                            rs.getString("rule_version"),
                            rs.getInt("enabled") == 1),
                    catalogVersion);
        } catch (DataAccessException e) {
            log.warn("loadPublishedRules failed: {}", e.getMessage());
            return List.of();
        }
    }

    public boolean hasPublishedContent() {
        Optional<String> ver = findPublishedVersion();
        if (ver.isEmpty()) {
            return false;
        }
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM legal_authority_article WHERE catalog_version=? AND review_status='PUBLISHED'",
                    Integer.class,
                    ver.get());
            return n != null && n > 0;
        } catch (DataAccessException e) {
            return false;
        }
    }

    /** 空库时把 classpath 种子写入并发布。 */
    public void seedPublishedRelease(
            String catalogVersion,
            List<LegalAuthorityArticle> articles,
            List<ContractIssueRule> rules) {
        if (!StringUtils.hasText(catalogVersion) || articles == null || articles.isEmpty()) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_authority_release
                      (catalog_version, status, publisher, note, published_at)
                    VALUES (?, 'PUBLISHED', 'system', 'classpath bootstrap', ?)
                    ON DUPLICATE KEY UPDATE status='PUBLISHED', published_at=VALUES(published_at)
                    """,
                    catalogVersion,
                    Timestamp.from(Instant.now()));
            for (LegalAuthorityArticle a : articles) {
                upsertAuthorityMeta(catalogVersion, a);
                upsertArticle(catalogVersion, a);
            }
            if (rules != null) {
                for (ContractIssueRule r : rules) {
                    upsertRule(catalogVersion, r);
                }
            }
            log.info("AuthorityCatalogStore seeded version={} articles={} rules={}",
                    catalogVersion, articles.size(), rules == null ? 0 : rules.size());
        } catch (DataAccessException e) {
            log.warn("seedPublishedRelease skipped: {}", e.getMessage());
        }
    }

    public long stageCandidate(
            String authorityId,
            String authorityName,
            String articleNo,
            String articleText,
            String citationText,
            String proposedLevel,
            String sourceUrl) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement(
                    """
                    INSERT INTO legal_authority_article_staging
                      (authority_id, authority_name, article_no, article_text, citation_text,
                       proposed_level, source_url, review_status)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')
                    """,
                    new String[] {"staging_id"});
            ps.setString(1, authorityId);
            ps.setString(2, authorityName);
            ps.setString(3, articleNo);
            ps.setString(4, articleText);
            ps.setString(5, citationText);
            ps.setString(6, StringUtils.hasText(proposedLevel) ? proposedLevel : "B_SUPPORTING");
            ps.setString(7, sourceUrl);
            return ps;
        }, keys);
        Number id = keys.getKey();
        return id == null ? 0L : id.longValue();
    }

    public static final String ALLOW_A_PRIMARY_MARKER = "ALLOW_A_PRIMARY";

    public int approveStaging(long stagingId, String reviewNote) {
        return approveStaging(stagingId, reviewNote, false);
    }

    /**
     * @param allowPrimary true 时受控升格为 A_PRIMARY：review_note 写入 {@code ALLOW_A_PRIMARY}，
     *                     且名称/条号/正文须通过形式核验；发布时才真正进入 A 级目录。
     */
    public int approveStaging(long stagingId, String reviewNote, boolean allowPrimary) {
        String note = reviewNote == null ? "" : reviewNote.trim();
        if (allowPrimary) {
            List<StagingRow> rows = jdbc.query(
                    """
                    SELECT staging_id, authority_id, authority_name, article_no, article_text, citation_text,
                           proposed_level, source_url, review_note
                    FROM legal_authority_article_staging
                    WHERE staging_id=? AND review_status='PENDING'
                    """,
                    (rs, i) -> new StagingRow(
                            rs.getLong("staging_id"),
                            rs.getString("authority_id"),
                            rs.getString("authority_name"),
                            rs.getString("article_no"),
                            rs.getString("article_text"),
                            rs.getString("citation_text"),
                            rs.getString("proposed_level"),
                            rs.getString("source_url"),
                            rs.getString("review_note")),
                    stagingId);
            if (rows.isEmpty()) {
                return 0;
            }
            StagingRow row = rows.get(0);
            if (!note.contains(ALLOW_A_PRIMARY_MARKER)) {
                note = (note.isEmpty() ? "" : note + " | ") + ALLOW_A_PRIMARY_MARKER;
            }
            StagingRow promoted = new StagingRow(
                    row.stagingId(),
                    row.authorityId(),
                    row.authorityName(),
                    row.articleNo(),
                    row.articleText(),
                    row.citationText(),
                    "A_PRIMARY",
                    row.sourceUrl(),
                    note);
            if (!allowsPrimaryPromotion(promoted)) {
                throw new IllegalArgumentException(
                        "无法升格为 A_PRIMARY：须为正式法律/司法解释名称、第N条、正文≥10字，且 note 含 "
                                + ALLOW_A_PRIMARY_MARKER);
            }
            return jdbc.update(
                    """
                    UPDATE legal_authority_article_staging
                    SET review_status='APPROVED', review_note=?, reviewed_at=?, proposed_level='A_PRIMARY'
                    WHERE staging_id=? AND review_status='PENDING'
                    """,
                    note,
                    Timestamp.from(Instant.now()),
                    stagingId);
        }
        return jdbc.update(
                """
                UPDATE legal_authority_article_staging
                SET review_status='APPROVED', review_note=?, reviewed_at=?
                WHERE staging_id=? AND review_status='PENDING'
                """,
                note,
                Timestamp.from(Instant.now()),
                stagingId);
    }
    public int rejectStaging(long stagingId, String reviewNote) {
        return jdbc.update(
                """
                UPDATE legal_authority_article_staging
                SET review_status='REJECTED', review_note=?, reviewed_at=?
                WHERE staging_id=? AND review_status IN ('PENDING','APPROVED')
                """,
                reviewNote,
                Timestamp.from(Instant.now()),
                stagingId);
    }

    public List<Map<String, Object>> listStaging(String status) {
        try {
            if (StringUtils.hasText(status)) {
                return jdbc.queryForList(
                        """
                        SELECT staging_id, authority_id, authority_name, article_no, article_text,
                               citation_text, proposed_level, source_url, review_status, review_note,
                               created_at, reviewed_at
                        FROM legal_authority_article_staging
                        WHERE review_status=?
                        ORDER BY staging_id DESC
                        """,
                        status.trim().toUpperCase());
            }
            return jdbc.queryForList(
                    """
                    SELECT staging_id, authority_id, authority_name, article_no, article_text,
                           citation_text, proposed_level, source_url, review_status, review_note,
                           created_at, reviewed_at
                    FROM legal_authority_article_staging
                    WHERE review_status IN ('PENDING','APPROVED')
                    ORDER BY staging_id DESC
                    """);
        } catch (DataAccessException e) {
            log.warn("listStaging failed: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 将已 APPROVED 的 staging 发布为新 catalog_version；旧 PUBLISHED 标记 SUPERSEDED。
     * 整段事务：中途失败必须回滚，避免出现“无 PUBLISHED 版本”。
     * 返回本轮新写入的 staging 条文数。
     */
    @Transactional(rollbackFor = Exception.class)
    public int publishApprovedToVersion(String newVersion, String publisher, String note) {
        if (!StringUtils.hasText(newVersion)) {
            throw new IllegalArgumentException("catalogVersion 不能为空");
        }
        String base = findPublishedVersion().orElse(null);
        List<LegalAuthorityArticle> carry = base == null ? List.of() : loadPublishedArticles(base);
        List<ContractIssueRule> rules = base == null ? List.of() : loadPublishedRules(base);

        jdbc.update(
                "UPDATE legal_authority_release SET status='SUPERSEDED' WHERE status='PUBLISHED'");
        jdbc.update(
                """
                INSERT INTO legal_authority_release
                  (catalog_version, status, publisher, note, published_at)
                VALUES (?, 'PUBLISHED', ?, ?, ?)
                ON DUPLICATE KEY UPDATE status='PUBLISHED', publisher=VALUES(publisher),
                  note=VALUES(note), published_at=VALUES(published_at)
                """,
                newVersion,
                publisher,
                note,
                Timestamp.from(Instant.now()));

        for (LegalAuthorityArticle a : carry) {
            upsertAuthorityMeta(newVersion, a);
            upsertArticle(newVersion, a);
        }
        for (ContractIssueRule r : rules) {
            upsertRule(newVersion, r);
        }

        List<StagingRow> approved = jdbc.query(
                """
                SELECT staging_id, authority_id, authority_name, article_no, article_text, citation_text,
                       proposed_level, source_url, review_note
                FROM legal_authority_article_staging
                WHERE review_status='APPROVED'
                ORDER BY staging_id
                """,
                (rs, i) -> new StagingRow(
                        rs.getLong("staging_id"),
                        rs.getString("authority_id"),
                        rs.getString("authority_name"),
                        rs.getString("article_no"),
                        rs.getString("article_text"),
                        rs.getString("citation_text"),
                        rs.getString("proposed_level"),
                        rs.getString("source_url"),
                        rs.getString("review_note")));

        int published = 0;
        for (StagingRow s : approved) {
            AuthorityLevel level = parseLevel(s.proposedLevel());
            if (level == AuthorityLevel.A_PRIMARY) {
                if (!allowsPrimaryPromotion(s)) {
                    log.warn(
                            "skip A_PRIMARY staging without controlled promotion stagingId={} name={}",
                            s.stagingId(),
                            s.authorityName());
                    continue;
                }
            }
            String articleId = s.authorityId() + "-" + s.articleNo().replaceAll("[^0-9A-Za-z]", "");
            LegalAuthorityArticle article = new LegalAuthorityArticle(
                    articleId,
                    s.authorityId(),
                    s.authorityName(),
                    s.articleNo(),
                    s.articleText(),
                    StringUtils.hasText(s.citationText())
                            ? s.citationText()
                            : s.authorityName() + s.articleNo(),
                    level,
                    "CURRENT",
                    "stg-" + s.stagingId());
            upsertAuthorityMeta(newVersion, article);
            upsertArticle(newVersion, article);
            jdbc.update(
                    "UPDATE legal_authority_article_staging SET review_status='PUBLISHED' WHERE staging_id=?",
                    s.stagingId());
            published++;
        }
        return published;
    }

    /** 受控升格：审批 note 含 ALLOW_A_PRIMARY，且名称/条号/正文形式合格。 */
    static boolean allowsPrimaryPromotion(StagingRow s) {
        if (s == null) {
            return false;
        }
        String note = s.reviewNote() == null ? "" : s.reviewNote();
        if (!note.contains(ALLOW_A_PRIMARY_MARKER)) {
            return false;
        }
        if (!StringUtils.hasText(s.authorityName()) || s.authorityName().trim().length() < 4) {
            return false;
        }
        String name = s.authorityName();
        if (!(name.contains("法") || name.contains("解释") || name.contains("规定") || name.contains("条例"))) {
            return false;
        }
        if (!StringUtils.hasText(s.articleNo()) || !s.articleNo().matches(".*第\\d+条.*")) {
            return false;
        }
        return StringUtils.hasText(s.articleText()) && s.articleText().trim().length() >= 10;
    }

    private void upsertAuthorityMeta(String catalogVersion, LegalAuthorityArticle a) {
        jdbc.update(
                """
                INSERT INTO legal_authority_catalog
                  (authority_id, catalog_version, authority_name, authority_type, authority_level,
                   current_version_hash, source_url, review_status, updated_at)
                VALUES (?, ?, ?, 'LAW', ?, ?, NULL, 'PUBLISHED', ?)
                ON DUPLICATE KEY UPDATE
                  authority_name=VALUES(authority_name),
                  authority_level=VALUES(authority_level),
                  current_version_hash=VALUES(current_version_hash),
                  review_status='PUBLISHED',
                  updated_at=VALUES(updated_at)
                """,
                a.authorityId(),
                catalogVersion,
                a.authorityName(),
                a.level().name(),
                a.versionHash(),
                Timestamp.from(Instant.now()));
    }

    private void upsertArticle(String catalogVersion, LegalAuthorityArticle a) {
        jdbc.update(
                """
                INSERT INTO legal_authority_article
                  (article_id, catalog_version, authority_id, article_no, article_text, citation_text,
                   authority_level, effective_status, version_hash, review_status, reviewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PUBLISHED', ?)
                ON DUPLICATE KEY UPDATE
                  article_text=VALUES(article_text),
                  citation_text=VALUES(citation_text),
                  authority_level=VALUES(authority_level),
                  version_hash=VALUES(version_hash),
                  review_status='PUBLISHED',
                  reviewed_at=VALUES(reviewed_at)
                """,
                a.articleId(),
                catalogVersion,
                a.authorityId(),
                a.articleNo(),
                a.articleText(),
                a.citationText(),
                a.level().name(),
                a.effectiveStatus(),
                a.versionHash(),
                Timestamp.from(Instant.now()));
    }

    private void upsertRule(String catalogVersion, ContractIssueRule r) {
        try {
            jdbc.update(
                    """
                    INSERT INTO contract_issue_rule
                      (rule_id, catalog_version, contract_type, issue_type, applicability_predicate,
                       required_evidence, authority_refs, conclusion_guard, rule_version, enabled)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                      required_evidence=VALUES(required_evidence),
                      authority_refs=VALUES(authority_refs),
                      conclusion_guard=VALUES(conclusion_guard),
                      rule_version=VALUES(rule_version),
                      enabled=VALUES(enabled)
                    """,
                    r.ruleId(),
                    catalogVersion,
                    r.contractType(),
                    r.issueType().name(),
                    "{}",
                    objectMapper.writeValueAsString(r.requiredEvidence()),
                    objectMapper.writeValueAsString(r.authorityArticleIds()),
                    objectMapper.writeValueAsString(r.conclusionGuards()),
                    r.ruleVersion(),
                    r.enabled() ? 1 : 0);
        } catch (Exception e) {
            throw new IllegalStateException("upsertRule failed: " + e.getMessage(), e);
        }
    }

    private String lookupAuthorityName(String catalogVersion, String authorityId) {
        try {
            List<String> names = jdbc.query(
                    """
                    SELECT authority_name FROM legal_authority_catalog
                    WHERE catalog_version=? AND authority_id=? LIMIT 1
                    """,
                    (rs, i) -> rs.getString(1),
                    catalogVersion,
                    authorityId);
            return names.isEmpty() ? authorityId : names.get(0);
        } catch (DataAccessException e) {
            return authorityId;
        }
    }

    private List<String> readJsonStringList(String json) {
        List<String> out = new ArrayList<>();
        if (!StringUtils.hasText(json)) {
            return out;
        }
        try {
            JsonNode arr = objectMapper.readTree(json);
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    if (n != null && StringUtils.hasText(n.asText())) {
                        out.add(n.asText());
                    }
                }
            }
        } catch (Exception ignored) {
            // ignore malformed
        }
        return out;
    }

    private static AuthorityLevel parseLevel(String raw) {
        try {
            return AuthorityLevel.valueOf(raw);
        } catch (Exception e) {
            return AuthorityLevel.B_SUPPORTING;
        }
    }

    record StagingRow(
            long stagingId,
            String authorityId,
            String authorityName,
            String articleNo,
            String articleText,
            String citationText,
            String proposedLevel,
            String sourceUrl,
            String reviewNote) {}
}
