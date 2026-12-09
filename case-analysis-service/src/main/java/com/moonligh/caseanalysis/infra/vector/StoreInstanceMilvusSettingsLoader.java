package com.moonligh.caseanalysis.infra.vector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从 snail-ai 的 store_instance 表解析 Milvus 连接参数。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class StoreInstanceMilvusSettingsLoader {

    // 查启用中的默认/首个指定类型实例
    private static final String SQL = """
            SELECT id, name, config
            FROM store_instance
            WHERE status = 1 AND type = ?
            ORDER BY is_default DESC, id ASC
            LIMIT 1
            """;

    // JDBC
    private final JdbcTemplate jdbcTemplate;
    // JSON 解析
    private final ObjectMapper objectMapper;
    // 向量配置
    private final VectorProperties vectorProperties;

    /**
     * 解析有效的 Milvus 设置：store-instance 优先，失败则回退 yml。
     */
    public MilvusConnectionSettings resolve() {
        // 强制只用 yml
        if ("yml".equalsIgnoreCase(vectorProperties.getSource())) {
            return fromYml("source=yml");
        }
        try {
            // 尝试读库
            Optional<MilvusConnectionSettings> fromDb = loadFromStoreInstance();
            if (fromDb.isPresent()) {
                return fromDb.get();
            }
            // 库中无启用实例
            log.warn("store_instance 未找到启用的 Milvus 实例，type={}，回退 legal-ai.vector.milvus",
                    vectorProperties.getStoreInstanceType());
        } catch (Exception e) {
            // 读库异常
            log.warn("读取 store_instance 失败，回退 yml，message={}", e.getMessage());
        }
        // yml 兜底
        return fromYml("fallback-yml");
    }

    /**
     * 从 store_instance 加载一条 Milvus 配置。
     */
    private Optional<MilvusConnectionSettings> loadFromStoreInstance() {
        // 实例类型（2=Milvus）
        Integer type = vectorProperties.getStoreInstanceType();
        return jdbcTemplate.query(SQL, rs -> {
            // 无记录
            if (!rs.next()) {
                return Optional.empty();
            }
            // 行字段
            long id = rs.getLong("id");
            String name = rs.getString("name");
            String configJson = rs.getString("config");
            // 解析 JSON
            MilvusConnectionSettings settings;
            try {
                settings = parseConfig(configJson);
            } catch (Exception e) {
                throw new IllegalStateException("解析 store_instance.config 失败，id=" + id, e);
            }
            // 标记来源
            settings.setSource("store-instance#" + id + ":" + name);
            // 打加载成功日志
            log.info("已从 store_instance 加载 Milvus 配置，id={}, name={}, host={}, port={}",
                    id, name, settings.getHost(), settings.getPort());
            return Optional.of(settings);
        }, type);
    }

    /**
     * 将 config JSON 合并到以 yml 为底的设置上。
     */
    private MilvusConnectionSettings parseConfig(String configJson) throws Exception {
        // 先用 yml 打底，缺字段可回填
        MilvusConnectionSettings settings = fromYml("partial");
        if (!StringUtils.hasText(configJson)) {
            return settings;
        }
        // 解析 JSON
        JsonNode root = objectMapper.readTree(configJson);
        if (root.hasNonNull("host")) {
            settings.setHost(root.get("host").asText());
        }
        if (root.has("port") && !root.get("port").isNull()) {
            settings.setPort(root.get("port").asInt(settings.getPort()));
        }
        if (root.hasNonNull("database")) {
            settings.setDatabase(root.get("database").asText());
        }
        if (root.hasNonNull("token")) {
            settings.setToken(root.get("token").asText());
        }
        // snail-ai / MCP 模板可能用 user + password
        if (!StringUtils.hasText(settings.getToken())
                && root.hasNonNull("user")
                && root.hasNonNull("password")) {
            settings.setToken(root.get("user").asText() + ":" + root.get("password").asText());
        }
        if (root.hasNonNull("collectionPrefix")) {
            settings.setCollectionPrefix(root.get("collectionPrefix").asText());
        }
        return settings;
    }

    /**
     * 从 yml 组装连接设置。
     *
     * @param source 来源标记（仅日志/排查用）
     */
    private MilvusConnectionSettings fromYml(String source) {
        // yml 中的 milvus 段
        VectorProperties.Milvus m = vectorProperties.getMilvus();
        MilvusConnectionSettings s = new MilvusConnectionSettings();
        s.setHost(m.getHost());
        s.setPort(m.getPort());
        s.setDatabase(m.getDatabase());
        s.setToken(m.getToken());
        s.setCollectionPrefix(m.getCollectionPrefix());
        s.setSource(source);
        return s;
    }

    /**
     * 运行时有效的 Milvus 连接参数（不落库、不含密钥输出到安全 Map）。
     */
    @lombok.Data
    public static class MilvusConnectionSettings {

        /** 主机 */
        private String host;
        /** 端口 */
        private int port;
        /** 数据库名 */
        private String database = "default";
        /** 鉴权 token */
        private String token;
        /** 集合名前缀 */
        private String collectionPrefix;
        /** 配置来源标记 */
        private String source;

        /**
         * 转成可对外展示的安全字段（不含 token）。
         */
        public Map<String, Object> toSafeMap() {
            return Map.of(
                    "source", source == null ? "" : source,
                    "host", host == null ? "" : host,
                    "port", port,
                    "database", database == null ? "" : database,
                    "collectionPrefix", collectionPrefix == null ? "" : collectionPrefix
            );
        }
    }
}
