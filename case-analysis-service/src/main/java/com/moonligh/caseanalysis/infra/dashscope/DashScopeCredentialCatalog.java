package com.moonligh.caseanalysis.infra.dashscope;

import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Endpoint;
import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Inputs;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 百炼默认凭证：优先 {@code legal_model_provider}（protocol=dashscope），回落 {@code legal_dashscope_config}，再回落 yml。
 */
@Log4j2
@Component
public class DashScopeCredentialCatalog {

    private final JdbcTemplate jdbc;
    private final String ymlApiKey;
    private final String ymlBaseUrl;
    private final String ymlCompatibleBaseUrl;
    private final String ymlWorkspaceId;
    private final AtomicReference<Cred> current = new AtomicReference<>();

    public DashScopeCredentialCatalog(
            @Value("${legal-ai.case-analysis-prompt.url:}") String jdbcUrl,
            @Value("${legal-ai.case-analysis-prompt.username:}") String jdbcUser,
            @Value("${legal-ai.case-analysis-prompt.password:}") String jdbcPassword,
            @Value("${spring.ai.dashscope.api-key:}") String ymlApiKey,
            @Value("${spring.ai.dashscope.base-url:}") String ymlBaseUrl,
            @Value("${spring.ai.dashscope.compatible-base-url:}") String ymlCompatibleBaseUrl,
            @Value("${spring.ai.dashscope.workspace-id:}") String ymlWorkspaceId) {
        this.ymlApiKey = ymlApiKey == null ? "" : ymlApiKey.trim();
        this.ymlBaseUrl = ModelEndpointResolver.normalizeNativeBaseUrl(ymlBaseUrl);
        this.ymlCompatibleBaseUrl = StringUtils.hasText(ymlCompatibleBaseUrl)
                ? ModelEndpointResolver.normalizeCompatibleBaseUrl(ymlCompatibleBaseUrl)
                : ModelEndpointResolver.defaultCompatibleFromNative(this.ymlBaseUrl);
        this.ymlWorkspaceId = ymlWorkspaceId == null ? "" : ymlWorkspaceId.trim();
        if (StringUtils.hasText(jdbcUrl)) {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(jdbcUrl);
            ds.setUsername(jdbcUser);
            ds.setPassword(jdbcPassword);
            this.jdbc = new JdbcTemplate(ds);
            refresh();
        } else {
            this.jdbc = null;
            current.set(fallback());
            log.info("模型凭证 JDBC 未配置，百炼默认凭证使用 yml");
        }
    }

    public Cred current() {
        Cred c = current.get();
        return c != null ? c : fallback();
    }

    public Endpoint currentEndpoint() {
        Cred c = current();
        return ModelEndpointResolver.resolve(new Inputs(
                ModelEndpointResolver.PROTOCOL_DASHSCOPE,
                c.fromDb() ? c.apiKey() : "",
                c.fromDb() ? c.baseUrl() : "",
                c.fromDb() ? c.compatibleBaseUrl() : "",
                c.fromDb() ? c.workspaceId() : "",
                "",
                "",
                ymlApiKey,
                ymlBaseUrl,
                ymlCompatibleBaseUrl,
                ymlWorkspaceId));
    }

    public Endpoint resolveRow(Map<String, Object> row) {
        if (row == null || row.isEmpty()) {
            return currentEndpoint();
        }
        return ModelEndpointResolver.resolve(new Inputs(
                str(row.get("protocol")),
                str(row.get("providerApiKey")),
                str(row.get("providerApiEndpoint")),
                str(row.get("compatibleBaseUrl")),
                str(row.get("workspaceId")),
                str(row.get("modelApiKey")),
                str(row.get("modelApiEndpoint")),
                ymlApiKey,
                ymlBaseUrl,
                ymlCompatibleBaseUrl,
                ymlWorkspaceId));
    }

    /** 从库重载百炼凭证（启动时调用；改库后请调 /legal-ai/infra/catalog/refresh）。 */
    public void refresh() {
        if (jdbc == null) {
            current.set(fallback());
            return;
        }
        try {
            Cred fromProvider = loadFromProvider();
            if (fromProvider != null && StringUtils.hasText(fromProvider.apiKey())) {
                current.set(fromProvider);
                log.info(
                        "已从提供商加载百炼凭证 baseUrl={} compatibleBaseUrl={} workspace={}",
                        fromProvider.baseUrl(),
                        fromProvider.compatibleBaseUrl(),
                        fromProvider.workspaceId());
                return;
            }
            Cred legacy = loadFromLegacyTable();
            if (legacy != null && StringUtils.hasText(legacy.apiKey())) {
                current.set(legacy);
                log.info(
                        "已从 legal_dashscope_config 加载百炼凭证 baseUrl={} compatibleBaseUrl={} workspace={}",
                        legacy.baseUrl(),
                        legacy.compatibleBaseUrl(),
                        legacy.workspaceId());
                return;
            }
            current.set(fallback());
        } catch (Exception e) {
            log.warn("读取模型凭证失败，回落 yml：{}", e.getMessage());
            current.set(fallback());
        }
    }

    private Cred loadFromProvider() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT api_key AS apiKey, api_endpoint AS baseUrl,
                           compatible_base_url AS compatibleBaseUrl, workspace_id AS workspaceId
                    FROM legal_model_provider
                    WHERE is_enabled=1 AND (protocol='dashscope' OR provider_key='dashscope')
                    ORDER BY CASE WHEN provider_key='dashscope' THEN 0 ELSE 1 END, id
                    LIMIT 1
                    """);
            if (rows.isEmpty() || !StringUtils.hasText(str(rows.get(0).get("apiKey")))) {
                return null;
            }
            return toCred(rows.get(0), true);
        } catch (Exception e) {
            log.debug("读取 legal_model_provider 凭证失败：{}", e.getMessage());
            return null;
        }
    }

    private Cred loadFromLegacyTable() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT api_key AS apiKey, base_url AS baseUrl,
                           compatible_base_url AS compatibleBaseUrl, workspace_id AS workspaceId
                    FROM legal_dashscope_config WHERE id=1
                    """);
            if (rows.isEmpty() || !StringUtils.hasText(str(rows.get(0).get("apiKey")))) {
                return null;
            }
            return toCred(rows.get(0), true);
        } catch (Exception e) {
            log.debug("读取 legal_dashscope_config 失败：{}", e.getMessage());
            return null;
        }
    }

    private Cred toCred(Map<String, Object> r, boolean fromDb) {
        String key = str(r.get("apiKey"));
        String base = ModelEndpointResolver.normalizeNativeBaseUrl(str(r.get("baseUrl")));
        if (!StringUtils.hasText(base)) {
            base = ymlBaseUrl;
        }
        String compatible = ModelEndpointResolver.normalizeCompatibleBaseUrl(str(r.get("compatibleBaseUrl")));
        if (!StringUtils.hasText(compatible)) {
            compatible = StringUtils.hasText(ymlCompatibleBaseUrl)
                    ? ymlCompatibleBaseUrl
                    : ModelEndpointResolver.defaultCompatibleFromNative(base);
        }
        String ws = str(r.get("workspaceId"));
        if (!StringUtils.hasText(ws)) {
            ws = ymlWorkspaceId;
        }
        return new Cred(key, base, compatible, ws, fromDb);
    }

    private Cred fallback() {
        return new Cred(ymlApiKey, ymlBaseUrl, ymlCompatibleBaseUrl, ymlWorkspaceId, false);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    public record Cred(
            String apiKey, String baseUrl, String compatibleBaseUrl, String workspaceId, boolean fromDb) {}
}
