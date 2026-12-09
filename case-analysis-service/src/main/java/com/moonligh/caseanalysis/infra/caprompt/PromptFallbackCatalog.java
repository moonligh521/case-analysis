package com.moonligh.caseanalysis.infra.caprompt;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Prompt 最后一跳：读 {@code legal_prompt_fallback}，不读 Java 稿。
 * {@code prompt_key} 稳定，后续可迁 Nacos。
 */
@Log4j2
@Component
public class PromptFallbackCatalog {

    private final JdbcTemplate jdbc;
    private final AtomicReference<Map<String, String>> byDomainAlias =
            new AtomicReference<>(Map.of());

    public PromptFallbackCatalog(CaseAnalysisPromptProperties properties) {
        if (properties != null && properties.isEnabled() && StringUtils.hasText(properties.getUrl())) {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(withMysqlTimeouts(properties.getUrl()));
            ds.setUsername(properties.getUsername());
            ds.setPassword(properties.getPassword());
            this.jdbc = new JdbcTemplate(ds);
            this.jdbc.setQueryTimeout(20);
            refresh();
        } else {
            this.jdbc = null;
        }
    }

    static String withMysqlTimeouts(String url) {
        if (!StringUtils.hasText(url) || url.contains("socketTimeout=")) {
            return url;
        }
        String sep = url.contains("?") ? "&" : "?";
        return url + sep + "connectTimeout=8000&socketTimeout=20000";
    }

    public void refresh() {
        if (jdbc == null) {
            return;
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT domain, alias_code, system_text
                    FROM legal_prompt_fallback
                    WHERE enabled = 1
                    """);
            Map<String, String> next = new HashMap<>();
            for (Map<String, Object> row : rows) {
                String domain = str(row.get("domain"));
                String alias = str(row.get("alias_code"));
                String text = str(row.get("system_text"));
                if (!StringUtils.hasText(domain) || !StringUtils.hasText(alias) || !StringUtils.hasText(text)) {
                    continue;
                }
                next.put(key(domain, alias), text.trim());
            }
            applySnapshot(next);
            log.debug("legal_prompt_fallback 已刷新，行数={}", next.size());
        } catch (Exception e) {
            log.warn("legal_prompt_fallback 刷新失败，保留旧缓存：{}", e.getMessage());
        }
    }

    /** 单测注入；key = domain + '/' + alias_code。 */
    public void applySnapshot(Map<String, String> next) {
        byDomainAlias.set(next == null ? Map.of() : Collections.unmodifiableMap(next));
    }

    public String get(String domain, String aliasCode) {
        if (!StringUtils.hasText(domain) || !StringUtils.hasText(aliasCode)) {
            return "";
        }
        return byDomainAlias.get().getOrDefault(key(domain, aliasCode), "");
    }

    public static String key(String domain, String aliasCode) {
        return domain + "/" + aliasCode;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
