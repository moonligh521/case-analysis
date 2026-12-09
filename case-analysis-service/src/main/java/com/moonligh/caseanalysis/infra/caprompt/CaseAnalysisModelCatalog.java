package com.moonligh.caseanalysis.infra.caprompt;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.dashscope.BailianChatFactory;
import com.moonligh.caseanalysis.infra.dashscope.DashScopeCredentialCatalog;
import com.moonligh.caseanalysis.infra.dashscope.OcrModelLookup;
import com.moonligh.caseanalysis.infra.dashscope.ModelEndpointResolver.Endpoint;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 案情分析业务模型：后台生效模型 + 按提供商协议解析凭证（百炼或直连商家）。
 */
@Log4j2
@Component
public class CaseAnalysisModelCatalog implements OcrModelLookup {

    private final CaseAnalysisPromptProperties properties;
    private final BailianChatFactory bailianChatFactory;
    private final DashScopeCredentialCatalog credentialCatalog;
    private final JdbcTemplate jdbc;
    private final AtomicReference<ManagedModel> current = new AtomicReference<>();
    private final AtomicReference<ManagedModel> ocr = new AtomicReference<>();
    private final AtomicReference<ManagedModel> embedding = new AtomicReference<>();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.opinion.P05ModelPolicy p05ModelPolicy;

    public CaseAnalysisModelCatalog(
            CaseAnalysisPromptProperties properties,
            BailianChatFactory bailianChatFactory,
            DashScopeCredentialCatalog credentialCatalog) {
        this.properties = properties;
        this.bailianChatFactory = bailianChatFactory;
        this.credentialCatalog = credentialCatalog;
        if (properties.isEnabled() && StringUtils.hasText(properties.getUrl())) {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(properties.getUrl());
            ds.setUsername(properties.getUsername());
            ds.setPassword(properties.getPassword());
            this.jdbc = new JdbcTemplate(ds);
            refresh();
        } else {
            this.jdbc = null;
            log.info("案情分析模型中台未启用，使用 yml/库默认模型");
        }
    }

    /**
     * 取后台生效模型的客户端。
     *
     * @param stage 本次调用所属业务环节，透传给工厂用于 token 明细的环节标签
     */
    public ChatClient chatClient(LlmCallStageEnum stage) {
        ManagedModel m = current.get();
        if (m != null && StringUtils.hasText(m.modelName())) {
            return bailianChatFactory.chatClient(stage, m.endpoint(), m.modelName());
        }
        return bailianChatFactory.chatClient(stage);
    }

    /**
     * 无节点码的调用方（如旁路评测）自带环节。
     *
     * @param stage 本次调用所属业务环节
     */
    public ChatClient.ChatClientRequestSpec prompt(LlmCallStageEnum stage) {
        return promptInternal(null, null, stage);
    }

    /**
     * 旁路评测专用：独立 HTTP 连接池 + 百炼 DeepSeek 等模型，不占用主链路 DashScope 并发。
     */
    public ChatClient.ChatClientRequestSpec evalPrompt(
            LlmCallStageEnum stage,
            RestClient.Builder evalRestClientBuilder,
            String modelOverride,
            Long modelIdOverride) {
        String name = resolveEvalModelName(modelOverride, modelIdOverride);
        Endpoint ep = resolveChatEndpoint(modelIdOverride);
        ChatClient.ChatClientRequestSpec spec =
                bailianChatFactory.chatClient(stage, ep, name, evalRestClientBuilder).prompt();
        if (isBailianDeepSeek(name)) {
            spec = spec.options(OpenAiChatOptions.builder()
                    .model(name)
                    .temperature(0.0)
                    .extraBody(Map.of("enable_thinking", false)));
        }
        return spec;
    }

    private String resolveEvalModelName(String modelOverride, Long modelIdOverride) {
        if (modelIdOverride != null) {
            String fromDb = resolveChatName(modelIdOverride, null);
            if (StringUtils.hasText(fromDb)) {
                return fromDb;
            }
        }
        if (StringUtils.hasText(modelOverride)) {
            return modelOverride.trim();
        }
        return resolveChatName(null, null);
    }

    private static boolean isBailianDeepSeek(String modelName) {
        return StringUtils.hasText(modelName) && modelName.toLowerCase().contains("deepseek");
    }

    /**
     * 案情分析流水线入口：环节由节点码推导，Runner 与各 Agent 无需感知埋点。
     *
     * @param modelIdOverride 覆盖模型 ID，空则用节点默认或后台生效模型
     * @param nodeCode        节点码（如 P03），同时决定 token 明细里的环节标签
     */
    public ChatClient.ChatClientRequestSpec prompt(Long modelIdOverride, String nodeCode) {
        return prompt(modelIdOverride, nodeCode, null);
    }

    /**
     * @param modelNameOverride 非空时覆盖节点默认/后台生效模型名（用于 P05 failover）
     */
    public ChatClient.ChatClientRequestSpec prompt(Long modelIdOverride, String nodeCode, String modelNameOverride) {
        return promptInternal(modelIdOverride, nodeCode, modelNameOverride, LlmCallStageEnum.ofCaseAnalysisNode(nodeCode));
    }

    private ChatClient.ChatClientRequestSpec promptInternal(
            Long modelIdOverride, String nodeCode, LlmCallStageEnum stage) {
        return promptInternal(modelIdOverride, nodeCode, null, stage);
    }

    private ChatClient.ChatClientRequestSpec promptInternal(
            Long modelIdOverride, String nodeCode, String modelNameOverride, LlmCallStageEnum stage) {
        String name = StringUtils.hasText(modelNameOverride)
                ? modelNameOverride.trim()
                : resolveChatName(modelIdOverride, nodeCode);
        Endpoint ep = resolveChatEndpoint(modelIdOverride);
        ChatClient.ChatClientRequestSpec spec = StringUtils.hasText(name)
                ? bailianChatFactory.chatClient(stage, ep, name).prompt()
                : chatClient(stage).prompt();
        if (StringUtils.hasText(name)) {
            var opt = OpenAiChatOptions.builder()
                    .model(name)
                    .temperature(0.0);
            // P03 / 成果 Tab：压输出上限，避免长 JSON 拖穿阶段墙钟
            if ("P03".equals(nodeCode)) {
                opt = opt.maxTokens(2_200);
            } else if (isResultTabNode(nodeCode)) {
                opt = opt.maxTokens(1_800);
            } else if (appliesP05TokenCap(nodeCode) || "P04".equals(nodeCode)) {
                int cap = 2000;
                if (appliesP05TokenCap(nodeCode) && p05ModelPolicy != null) {
                    cap = Math.min(2000, Math.max(1, p05ModelPolicy.getMaxOutputTokens()));
                }
                opt = opt.maxTokens(cap);
            }
            spec = spec.options(opt);
        }
        return spec;
    }

    /** P05 及前缀节点（含 P05_BATCH_CONTRACT_DISPUTES）应用输出 token 上限。 */
    public boolean appliesP05TokenCap(String nodeCode) {
        return nodeCode != null && nodeCode.startsWith("P05");
    }

    private static boolean isResultTabNode(String nodeCode) {
        return "P06".equals(nodeCode)
                || "P07".equals(nodeCode)
                || "P08".equals(nodeCode)
                || "P09".equals(nodeCode)
                || "P10".equals(nodeCode);
    }

    public String ocrModelName() {
        ManagedModel m = ocr.get();
        return m != null && StringUtils.hasText(m.modelName()) ? m.modelName() : "";
    }

    public String embeddingModelName() {
        ManagedModel m = embedding.get();
        return m != null && StringUtils.hasText(m.modelName()) ? m.modelName() : "";
    }

    private String resolveChatName(Long modelIdOverride, String nodeCode) {
        if (modelIdOverride != null) {
            ManagedModel loaded = loadManaged(modelIdOverride);
            if (loaded != null && StringUtils.hasText(loaded.modelName())) {
                return loaded.modelName();
            }
        }
        String nodeDefault = PromptNodeDefaultModels.bailianName(nodeCode);
        if (StringUtils.hasText(nodeDefault)) {
            return nodeDefault;
        }
        ManagedModel m = current.get();
        return m != null ? m.modelName() : "";
    }

    private Endpoint resolveChatEndpoint(Long modelIdOverride) {
        if (modelIdOverride != null) {
            ManagedModel loaded = loadManaged(modelIdOverride);
            if (loaded != null && loaded.endpoint() != null) {
                return loaded.endpoint();
            }
        }
        ManagedModel m = current.get();
        if (m != null && m.endpoint() != null) {
            return m.endpoint();
        }
        return credentialCatalog.currentEndpoint();
    }

    public String currentModelLabel() {
        ManagedModel m = current.get();
        return m == null ? "dashscope-default" : m.modelName() + " #" + m.modelId();
    }

    public Long currentModelId() {
        ManagedModel m = current.get();
        return m == null ? null : m.modelId();
    }

    public String currentModelName() {
        ManagedModel m = current.get();
        return m == null ? "" : m.modelName();
    }

    /** 从库重载生效模型（启动时调用；改库后请调 /legal-ai/infra/catalog/refresh）。 */
    public void refresh() {
        if (jdbc == null || !properties.isUseAdminModel()) {
            current.set(null);
            ocr.set(null);
            embedding.set(null);
            return;
        }
        try {
            List<Map<String, Object>> gm;
            try {
                gm = jdbc.queryForList(
                        """
                        SELECT effective_model_id AS effectiveModelId, ocr_model_id AS ocrModelId,
                               embedding_model_id AS embeddingModelId
                        FROM legal_prompt_global_model WHERE id=1
                        """);
            } catch (Exception ignore) {
                gm = jdbc.queryForList(
                        "SELECT effective_model_id AS effectiveModelId FROM legal_prompt_global_model WHERE id=1");
            }
            Map<String, Object> row = gm.isEmpty() ? Map.of() : gm.get(0);
            current.set(loadManaged(toLong(row.get("effectiveModelId"))));
            ocr.set(loadManaged(toLong(row.get("ocrModelId"))));
            embedding.set(loadManaged(toLong(row.get("embeddingModelId"))));
            ManagedModel chat = current.get();
            if (chat != null) {
                log.debug("案情分析全局模型 chat={} ocr={} embedding={}",
                        chat.modelName(), ocrModelName(), embeddingModelName());
            }
        } catch (Exception e) {
            log.warn("刷新后台生效模型失败：{}", e.getMessage());
        }
    }

    private ManagedModel loadManaged(Long id) {
        if (id == null || jdbc == null) {
            return null;
        }
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    """
                    SELECT c.id, c.model_name AS modelName, c.is_enabled AS enabled,
                           c.api_key AS modelApiKey, c.api_endpoint AS modelApiEndpoint,
                           p.protocol, p.api_key AS providerApiKey, p.api_endpoint AS providerApiEndpoint,
                           p.compatible_base_url AS compatibleBaseUrl, p.workspace_id AS workspaceId
                    FROM legal_model_config c
                    LEFT JOIN legal_model_provider p ON p.id = c.provider_id
                    WHERE c.id=?
                    """,
                    id);
        } catch (Exception e) {
            rows = jdbc.queryForList(
                    """
                    SELECT id, model_name AS modelName, is_enabled AS enabled
                    FROM legal_model_config WHERE id=?
                    """,
                    id);
        }
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        if (!toBool(row.get("enabled"))) {
            return null;
        }
        String name = str(row.get("modelName"));
        if (!StringUtils.hasText(name)) {
            return null;
        }
        Endpoint ep = credentialCatalog.resolveRow(row);
        return new ManagedModel(id, name, id + "|" + name + "|" + ep.protocol(), ep);
    }

    private static Long toLong(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean toBool(Object o) {
        if (o instanceof Boolean b) {
            return b;
        }
        if (o instanceof Number n) {
            return n.intValue() != 0;
        }
        return Boolean.parseBoolean(String.valueOf(o));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private record ManagedModel(Long modelId, String modelName, String fingerprint, Endpoint endpoint) {}
}
