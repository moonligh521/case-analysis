package com.moonligh.caseanalysis.common.knowledge.court;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从运营库加载启用中的法院目录，供前台搜索与抽取归一。
 */
@Log4j2
@Component
@ConditionalOnProperty(prefix = "legal-ai.pkulaw.account-db", name = "enabled", havingValue = "true")
public class CourtCatalog {

    private final JdbcTemplate jdbc;
    private final AtomicReference<List<CourtEntry>> cache = new AtomicReference<>(List.of());

    @Autowired
    public CourtCatalog(
            @Value("${legal-ai.pkulaw.account-db.url}") String url,
            @Value("${legal-ai.pkulaw.account-db.username}") String username,
            @Value("${legal-ai.pkulaw.account-db.password}") String password) {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
        ds.setUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        this.jdbc = new JdbcTemplate(ds);
        refresh();
    }

    CourtCatalog(List<CourtEntry> seeded) {
        this.jdbc = null;
        cache.set(List.copyOf(seeded == null ? List.of() : seeded));
    }

    public static CourtCatalog inMemory(List<CourtEntry> courts) {
        return new CourtCatalog(courts);
    }

    public List<CourtEntry> search(String keyword, String provinceName, String levelCode, int limit) {
        List<CourtEntry> filtered = new ArrayList<>();
        for (CourtEntry court : cache.get()) {
            if (StringUtils.hasText(provinceName) && !provinceName.equals(court.provinceName())) {
                continue;
            }
            if (StringUtils.hasText(levelCode) && !levelCode.equals(court.levelCode())) {
                continue;
            }
            filtered.add(court);
        }
        return CourtFuzzyMatcher.search(filtered, keyword, limit);
    }

    public Optional<CourtEntry> resolve(String raw) {
        return CourtFuzzyMatcher.resolve(cache.get(), raw);
    }

    public String resolveOfficialName(String raw) {
        return resolve(raw).map(CourtEntry::officialName).orElse(raw == null ? "" : raw.trim());
    }

    public void refresh() {
        if (jdbc == null) {
            return;
        }
        try {
            List<CourtEntry> rows = jdbc.query(
                    """
                    SELECT c.id, c.official_name, c.level_code, c.province_name, c.search_text, c.enabled
                    FROM legal_court c
                    WHERE c.enabled=1
                    ORDER BY c.level_code, c.official_name, c.id
                    """,
                    (rs, i) -> new CourtEntry(
                            rs.getLong("id"),
                            rs.getString("official_name"),
                            rs.getString("level_code"),
                            rs.getString("province_name"),
                            List.of(),
                            rs.getString("search_text"),
                            rs.getInt("enabled") == 1));
            Map<Long, List<String>> aliases = new HashMap<>();
            for (Map<String, Object> aliasRow : jdbc.queryForList(
                    "SELECT court_id AS courtId, alias FROM legal_court_alias ORDER BY id")) {
                long courtId = ((Number) aliasRow.get("courtId")).longValue();
                aliases.computeIfAbsent(courtId, k -> new ArrayList<>())
                        .add(String.valueOf(aliasRow.get("alias")));
            }
            List<CourtEntry> withAlias = new ArrayList<>(rows.size());
            for (CourtEntry row : rows) {
                withAlias.add(new CourtEntry(
                        row.id(),
                        row.officialName(),
                        row.levelCode(),
                        row.provinceName(),
                        aliases.getOrDefault(row.id(), List.of()),
                        row.searchText(),
                        row.enabled()));
            }
            cache.set(List.copyOf(withAlias));
            log.info("法院目录已加载，count={}", withAlias.size());
        } catch (Exception e) {
            log.warn("刷新法院目录失败，保留旧缓存: {}", e.getMessage());
        }
    }
}
