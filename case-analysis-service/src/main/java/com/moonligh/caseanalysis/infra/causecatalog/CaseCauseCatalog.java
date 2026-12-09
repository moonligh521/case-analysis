package com.moonligh.caseanalysis.infra.causecatalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从运营后台案由库加载现行民事案由；支持按条件检索（不全量返回）。
 */
@Log4j2
@Component
@ConditionalOnProperty(prefix = "legal-ai.pkulaw.account-db", name = "enabled", havingValue = "true")
public class CaseCauseCatalog {

    private final JdbcTemplate jdbc;
    private final AtomicReference<Snapshot> cache = new AtomicReference<>(Snapshot.empty());

    public CaseCauseCatalog(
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

    public List<CaseCauseEntry> all() {
        return cache.get().list();
    }

    public Optional<CaseCauseEntry> findByCode(String code) {
        if (!StringUtils.hasText(code)) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.get().byCode().get(code.trim()));
    }

    public Optional<CaseCauseEntry> findByName(String name) {
        if (!StringUtils.hasText(name)) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.get().byName().get(name.trim()));
    }

    public Optional<CaseCauseEntry> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.get().byId().get(id));
    }

    /**
     * 条件检索案由（默认最多 15 条，上限 20）。
     * 无关键词且无 parentCode 时返回空，避免随机一批误导 Agent。
     */
    public List<CaseCauseEntry> search(String keyword,
                                       Integer levelNo,
                                       String parentCode,
                                       Boolean leafOnly,
                                       int limit) {
        return search(keyword, levelNo, parentCode, leafOnly, limit, null);
    }

    /**
     * @param factContext 可选案情摘要，用于把与事实更相关的叶子排到前面
     */
    public List<CaseCauseEntry> search(String keyword,
                                       Integer levelNo,
                                       String parentCode,
                                       Boolean leafOnly,
                                       int limit,
                                       String factContext) {
        int lim = Math.min(Math.max(limit, 1), 20);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String parent = parentCode == null ? "" : parentCode.trim();
        if (!StringUtils.hasText(kw) && !StringUtils.hasText(parent)) {
            return List.of();
        }

        String factNorm = CaseCauseSelector.prepareEvidence(factContext);
        List<Scored> filtered = new ArrayList<>();
        for (CaseCauseEntry e : cache.get().list()) {
            if (levelNo != null && e.levelNo() != levelNo) {
                continue;
            }
            if (Boolean.TRUE.equals(leafOnly) && !e.leaf()) {
                continue;
            }
            if (StringUtils.hasText(parent)) {
                String code = e.code() == null ? "" : e.code();
                boolean underParent = code.startsWith(parent + ".") || code.equals(parent);
                if (!underParent) {
                    CaseCauseEntry p = cache.get().byCode().get(parent);
                    if (p != null) {
                        String path = e.fullPath() == null ? "" : e.fullPath();
                        underParent = path.contains(p.name())
                                || (e.parentId() != null && e.parentId().equals(p.id()));
                    }
                }
                if (!underParent) {
                    continue;
                }
            }
            if (StringUtils.hasText(kw)) {
                String name = e.name() == null ? "" : e.name().toLowerCase(Locale.ROOT);
                String path = e.fullPath() == null ? "" : e.fullPath().toLowerCase(Locale.ROOT);
                String code = e.code() == null ? "" : e.code().toLowerCase(Locale.ROOT);
                if (!(name.contains(kw) || path.contains(kw) || code.contains(kw))) {
                    continue;
                }
            }
            int kwRank = rankHit(e, kw);
            double factScore = StringUtils.hasText(factNorm) ? factBoost(e, factNorm, kw) : 0;
            filtered.add(new Scored(e, kwRank, factScore));
        }

        filtered.sort(Comparator
                .comparingDouble((Scored s) -> -s.factScore)
                .thenComparingInt(s -> s.kwRank)
                .thenComparing((Scored s) -> -specificity(s.entry, kw))
                .thenComparing((Scored s) -> -s.entry.levelNo())
                .thenComparing(s -> Boolean.TRUE.equals(s.entry.leaf()) ? 0 : 1)
                .thenComparing(s -> s.entry.name(), Comparator.nullsLast(String::compareTo)));

        List<CaseCauseEntry> out = new ArrayList<>(Math.min(lim, filtered.size()));
        for (int i = 0; i < filtered.size() && i < lim; i++) {
            out.add(filtered.get(i).entry);
        }
        return out;
    }

    public List<CaseCauseEntry> search(String keyword, int limit) {
        return search(keyword, null, null, null, limit, null);
    }

    /** 关键词越长且越贴近案由名，特异性越高 */
    private static int specificity(CaseCauseEntry e, String kw) {
        if (!StringUtils.hasText(kw)) {
            return e.leaf() ? 1 : 0;
        }
        String name = e.name() == null ? "" : e.name().toLowerCase(Locale.ROOT);
        String core = name.endsWith("纠纷") ? name.substring(0, name.length() - 2) : name;
        int score = 0;
        if (name.equals(kw) || core.equals(kw)) {
            score += 1000;
        }
        if (name.contains(kw)) {
            score += kw.length() * 10;
            // 关键词占案由名比例越高越好（「分期付款」优于仅「买卖」）
            if (core.length() > 0) {
                score += (kw.length() * 50) / core.length();
            }
        }
        if (e.leaf()) {
            score += 5;
        }
        return score;
    }

    private static double factBoost(CaseCauseEntry e, String factNorm, String kw) {
        // 轻量复用：特征词是否出现在事实中
        String name = e.name() == null ? "" : e.name();
        String core = CaseCauseSelector.stripSuffix(name);
        int longest = CaseCauseSelector.longestContainedRun(core, factNorm);
        double boost = longest * 3.0;
        for (String t : CaseCauseSelector.distinctiveTokens(core)) {
            if (factNorm.contains(t)) {
                boost += t.length() * 2.0;
            } else if (t.length() >= 3) {
                boost -= t.length() * 2.5;
            }
        }
        if (StringUtils.hasText(kw) && core.contains(kw) && factNorm.contains(kw)) {
            boost += kw.length();
        }
        return boost;
    }

    private static int rankHit(CaseCauseEntry e, String kw) {
        if (!StringUtils.hasText(kw)) {
            return 2;
        }
        String name = e.name() == null ? "" : e.name().toLowerCase(Locale.ROOT);
        String core = name.endsWith("纠纷") ? name.substring(0, name.length() - 2) : name;
        if (name.equals(kw) || core.equals(kw)) {
            return 0;
        }
        if (name.startsWith(kw) || core.startsWith(kw)) {
            return 1;
        }
        if (name.contains(kw)) {
            // 关键词更长 → 更靠前（通过 specificity 再排）
            return 2;
        }
        return 3;
    }

    /** 从库重载案由缓存（启动时调用；改库后请调 /legal-ai/infra/catalog/refresh）。 */
    public void refresh() {
        try {
            List<CaseCauseEntry> rows = jdbc.query(
                    """
                    SELECT c.id, c.code, c.name, c.full_path, c.level_no, c.is_leaf, c.parent_id
                    FROM legal_case_cause c
                    INNER JOIN legal_case_cause_version v ON v.id = c.version_id
                    WHERE v.case_type='CIVIL' AND v.is_current=1
                      AND c.enabled=1
                      AND (c.level_no >= 3 OR c.is_leaf=1)
                    ORDER BY c.level_no ASC, c.sort_no ASC, c.id ASC
                    """,
                    (rs, i) -> {
                        long parentId = rs.getLong("parent_id");
                        Long pid = rs.wasNull() ? null : parentId;
                        return new CaseCauseEntry(
                                rs.getLong("id"),
                                rs.getString("code"),
                                rs.getString("name"),
                                rs.getString("full_path"),
                                rs.getInt("level_no"),
                                rs.getInt("is_leaf") == 1,
                                pid);
                    });
            Map<String, CaseCauseEntry> byCode = new HashMap<>();
            Map<String, CaseCauseEntry> byName = new HashMap<>();
            Map<Long, CaseCauseEntry> byId = new HashMap<>();
            for (CaseCauseEntry e : rows) {
                if (e.code() != null) {
                    byCode.put(e.code(), e);
                }
                if (e.name() != null) {
                    byName.putIfAbsent(e.name(), e);
                }
                byId.put(e.id(), e);
            }
            cache.set(new Snapshot(List.copyOf(rows), Map.copyOf(byCode), Map.copyOf(byName), Map.copyOf(byId)));
            log.info("案由库已加载，count={}", rows.size());
        } catch (Exception e) {
            log.warn("刷新案由库失败，保留旧缓存: {}", e.getMessage());
        }
    }

    private record Scored(CaseCauseEntry entry, int kwRank, double factScore) {}

    private record Snapshot(
            List<CaseCauseEntry> list,
            Map<String, CaseCauseEntry> byCode,
            Map<String, CaseCauseEntry> byName,
            Map<Long, CaseCauseEntry> byId) {
        static Snapshot empty() {
            return new Snapshot(List.of(), Map.of(), Map.of(), Map.of());
        }
    }
}
