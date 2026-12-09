package com.moonligh.caseanalysis.service.caseanalysis.authority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import java.lang.reflect.Method;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** 发布事务：中途失败必须回滚，避免零 PUBLISHED 版本。 */
class AuthorityCatalogPublishTransactionTest {

    private DataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:auth_catalog_tx_" + System.nanoTime()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        dataSource = ds;
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(new ClassPathResource("caseanalysis/p04/h2-authority-catalog-schema.sql"));
        populator.execute(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        seedPublishedBase(jdbc);
    }

    @Test
    void publishApprovedToVersionDeclaresTransactionalRollbackForException() throws Exception {
        Method m = AuthorityCatalogStore.class.getMethod(
                "publishApprovedToVersion", String.class, String.class, String.class);
        Transactional ann = m.getAnnotation(Transactional.class);
        assertThat(ann).isNotNull();
        assertThat(ann.rollbackFor()).contains(Exception.class);

        AnnotationTransactionAttributeSource source = new AnnotationTransactionAttributeSource();
        TransactionAttribute attr = source.getTransactionAttribute(m, AuthorityCatalogStore.class);
        assertThat(attr).isNotNull();
        assertThat(attr.rollbackOn(new IllegalStateException("boom"))).isTrue();
    }

    @Test
    void failedPublishRollsBackAndKeepsPreviousPublishedVersion() {
        FailAfterNUpdatesJdbcTemplate failingJdbc = new FailAfterNUpdatesJdbcTemplate(dataSource, 3);
        AuthorityCatalogStore store =
                transactionalProxy(new AuthorityCatalogStore(failingJdbc, new ObjectMapper()));

        assertThat(publishedVersion(jdbc)).isEqualTo("v1");
        assertThat(countPublished(jdbc)).isEqualTo(1);

        assertThatThrownBy(() -> store.publishApprovedToVersion("v2-fail", "tester", "should-rollback"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("forced publish failure");

        assertThat(publishedVersion(jdbc)).isEqualTo("v1");
        assertThat(countPublished(jdbc)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(1) FROM legal_authority_release WHERE catalog_version='v2-fail'",
                        Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM legal_authority_release WHERE catalog_version='v1'",
                        String.class))
                .isEqualTo("PUBLISHED");
    }

    @Test
    void successfulPublishSwitchesPublishedVersionAtomically() {
        AuthorityCatalogStore store =
                transactionalProxy(new AuthorityCatalogStore(jdbc, new ObjectMapper()));
        int n = store.publishApprovedToVersion("v2", "tester", "ok");
        assertThat(n).isZero();
        assertThat(publishedVersion(jdbc)).isEqualTo("v2");
        assertThat(countPublished(jdbc)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM legal_authority_release WHERE catalog_version='v1'",
                        String.class))
                .isEqualTo("SUPERSEDED");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(1) FROM legal_authority_article WHERE catalog_version='v2' AND article_id='CC-626'",
                        Integer.class))
                .isEqualTo(1);
    }

    private AuthorityCatalogStore transactionalProxy(AuthorityCatalogStore target) {
        TransactionInterceptor interceptor = new TransactionInterceptor(
                new DataSourceTransactionManager(dataSource),
                new AnnotationTransactionAttributeSource());
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvice(interceptor);
        return (AuthorityCatalogStore) factory.getProxy();
    }

    private static void seedPublishedBase(JdbcTemplate jdbc) {
        jdbc.update(
                """
                INSERT INTO legal_authority_release(catalog_version, status, publisher, note, published_at)
                VALUES ('v1', 'PUBLISHED', 'system', 'base', CURRENT_TIMESTAMP)
                """);
        jdbc.update(
                """
                INSERT INTO legal_authority_catalog
                  (authority_id, catalog_version, authority_name, authority_type, authority_level,
                   current_version_hash, source_url, review_status, updated_at)
                VALUES ('CIVIL_CODE', 'v1', '民法典', 'LAW', 'A_PRIMARY', 'h1', NULL, 'PUBLISHED', CURRENT_TIMESTAMP)
                """);
        jdbc.update(
                """
                INSERT INTO legal_authority_article
                  (article_id, catalog_version, authority_id, article_no, article_text, citation_text,
                   authority_level, effective_status, version_hash, review_status, reviewed_at)
                VALUES ('CC-626', 'v1', 'CIVIL_CODE', '第626条', 'text', '《民法典》第626条',
                        'A_PRIMARY', 'CURRENT', 'v1', 'PUBLISHED', CURRENT_TIMESTAMP)
                """);
        jdbc.update(
                """
                INSERT INTO contract_issue_rule
                  (rule_id, catalog_version, contract_type, issue_type, applicability_predicate,
                   required_evidence, authority_refs, conclusion_guard, rule_version, enabled)
                VALUES ('RULE_PRICE_PAYMENT_DUE', 'v1', 'GENERAL_CONTRACT', ?, '{}',
                        '["付款条件"]', '["CC-626"]', '["UNPROVEN_CONDITION_NOT_DUE"]', '1', 1)
                """,
                ContractIssueType.PRICE_PAYMENT_DUE.name());
    }

    private static String publishedVersion(JdbcTemplate jdbc) {
        return jdbc.queryForObject(
                """
                SELECT catalog_version FROM legal_authority_release
                WHERE status='PUBLISHED' ORDER BY catalog_version DESC LIMIT 1
                """,
                String.class);
    }

    private static int countPublished(JdbcTemplate jdbc) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM legal_authority_release WHERE status='PUBLISHED'", Integer.class);
        return n == null ? 0 : n;
    }

    /** 第 N 次 update 抛错，模拟发布中途失败。 */
    static final class FailAfterNUpdatesJdbcTemplate extends JdbcTemplate {
        private final int failAt;
        private int updates;

        FailAfterNUpdatesJdbcTemplate(DataSource ds, int failAt) {
            super(ds);
            this.failAt = failAt;
        }

        @Override
        public int update(String sql, Object... args) {
            updates++;
            if (updates >= failAt) {
                throw new IllegalStateException("forced publish failure at update#" + updates + " sql=" + sql);
            }
            return super.update(sql, args);
        }
    }
}
