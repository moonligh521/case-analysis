package com.moonligh.caseanalysis.infra.pkulaw;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从运营后台库 legal_admin.legal_pku_account 读取默认账号 Token（启动加载；改库后按需刷新）。
 */
@Log4j2
@Component
@ConditionalOnProperty(prefix = "legal-ai.pkulaw.account-db", name = "enabled", havingValue = "true")
public class PkuLawAccountAuthResolver {

    private final JdbcTemplate jdbc;
    private final PkuLawProperties properties;
    private final AtomicReference<String> cachedAuth = new AtomicReference<>();

    public PkuLawAccountAuthResolver(
            PkuLawProperties properties,
            @Value("${legal-ai.pkulaw.account-db.url}") String url,
            @Value("${legal-ai.pkulaw.account-db.username}") String username,
            @Value("${legal-ai.pkulaw.account-db.password}") String password) {
        this.properties = properties;
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        this.jdbc = new JdbcTemplate(ds);
        refresh();
    }

    /** 当前应使用的 Authorization；无库配置时回落 yml */
    public String resolveAuthorization() {
        String cached = cachedAuth.get();
        if (StringUtils.hasText(cached)) {
            return cached;
        }
        return properties.getAuthorization();
    }

    /** 从库重载默认账号 Token（启动时调用；改库后请调 /legal-ai/infra/catalog/refresh）。 */
    public void refresh() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT authorization
                    FROM legal_pku_account
                    WHERE is_enabled=1 AND is_default=1
                    ORDER BY id ASC LIMIT 1
                    """);
            if (rows.isEmpty()) {
                rows = jdbc.queryForList(
                        """
                        SELECT authorization
                        FROM legal_pku_account
                        WHERE is_enabled=1
                        ORDER BY id ASC LIMIT 1
                        """);
            }
            if (!rows.isEmpty() && rows.get(0).get("authorization") != null) {
                String auth = String.valueOf(rows.get(0).get("authorization")).trim();
                if (StringUtils.hasText(auth)) {
                    cachedAuth.set(auth);
                    return;
                }
            }
            cachedAuth.set(null);
            log.info("legal_admin 无法宝默认账号，回落 yml authorization");
        } catch (Exception e) {
            log.warn("刷新北大法宝默认账号失败，继续使用缓存/yml: {}", e.getMessage());
        }
    }
}
