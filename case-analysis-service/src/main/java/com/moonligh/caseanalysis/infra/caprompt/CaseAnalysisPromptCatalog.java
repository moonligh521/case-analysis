package com.moonligh.caseanalysis.infra.caprompt;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisNodeContracts;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从 legal_admin 加载当前生效 Prompt。
 * <p>优先 {@code legal_prompt_agent_version}（包×Agent）；否则回退 {@code legal_prompt_version} 镜像；
 * 仍缺则 {@code legal_prompt_fallback}。不读 Java 稿。
 * 模型：案由包含 P00–P11；P00 优先包内，否则 WF_P00。
 */
@Log4j2
@Component
public class CaseAnalysisPromptCatalog implements MaterialPromptCatalog {

    private static final List<String> SEGMENT_KEYS = List.of(
            "roleTask", "inputDesc", "processRules", "outputDesc", "outputReq", "constraints", "prohibitions");

    /** 文书模版分段：入库但不得拼进 system prompt。 */
    static final String TEMPLATE_BODY_KEY = "templateBody";

    /** 用户消息模版分段（材料/OCR）。 */
    static final String USER_TEMPLATE_KEY = "userTemplate";

    private static final String SCHEMA_PREFIX =
            "输出必须符合以下结构化约定的单个对象，禁止用代码围栏包裹：\n";

    private final ObjectMapper objectMapper;
    private final PromptFallbackCatalog fallbackCatalog;
    private final CaseAnalysisPromptProperties properties;
    private final JdbcTemplate jdbc;
    private final AtomicReference<Map<String, Map<String, NodePrompt>>> cache =
            new AtomicReference<>(Map.of());

    public CaseAnalysisPromptCatalog(CaseAnalysisPromptProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, new PromptFallbackCatalog(properties));
    }

    @Autowired
    public CaseAnalysisPromptCatalog(
            CaseAnalysisPromptProperties properties,
            ObjectMapper objectMapper,
            PromptFallbackCatalog fallbackCatalog) {
        this.objectMapper = objectMapper;
        this.fallbackCatalog = fallbackCatalog == null ? new PromptFallbackCatalog(properties) : fallbackCatalog;
        this.properties = properties;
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
            log.info("案情分析 Prompt 中台未启用或未配置 url，仅使用 legal_prompt_fallback 缓存");
        }
    }

    /**
     * 解析节点 system prompt：P00 全局 + 命中案由包内节点；缺失则 {@code legal_prompt_fallback}。
     */
    public String systemPrompt(String nodeCode, String causeCode, String causeName) {
        if ("P00".equals(nodeCode)) {
            NodePrompt p00 = resolveNode("P00", causeCode, causeName);
            return p00 != null && StringUtils.hasText(p00.system())
                    ? p00.system()
                    : tableFallback("case_analysis", nodeCode);
        }
        NodePrompt node = resolveNode(nodeCode, causeCode, causeName);
        String base = node != null && StringUtils.hasText(node.system())
                ? node.system()
                : tableFallback("case_analysis", nodeCode);
        NodePrompt p00 = resolveNode("P00", causeCode, causeName);
        String p00Text = p00 != null && StringUtils.hasText(p00.system())
                ? p00.system()
                : tableFallback("case_analysis", "P00");
        if (StringUtils.hasText(p00Text)) {
            base = p00Text.trim() + "\n\n" + (base == null ? "" : base.trim());
        }
        Map<String, Object> schema = resolveSchema(nodeCode, node);
        return appendSchemaConstraint(nodeCode, base, schema);
    }

    /**
     * 企业版 Prompt 组合：基础节点 Prompt + 多个已发布 Overlay。
     * Overlay 仅追加规则正文，不接管 Schema；混合场景可按 capability 顺序组合。
     */
    public String systemPrompt(String nodeCode, String causeCode, String causeName, List<String> overlayWorkflows) {
        String base = systemPrompt(nodeCode, causeCode, causeName);
        if (overlayWorkflows == null || overlayWorkflows.isEmpty()) return base;
        StringBuilder out = new StringBuilder(base == null ? "" : base.trim());
        Map<String, Map<String, NodePrompt>> snap = cache.get();
        for (String workflow : overlayWorkflows) {
            if (!StringUtils.hasText(workflow)) continue;
            NodePrompt overlay = snap.getOrDefault(workflow.trim(), Map.of()).get(nodeCode);
            if (overlay == null || !StringUtils.hasText(overlay.system())) continue;
            out.append("\n\n【场景能力补充规则：").append(workflow.trim()).append("】\n")
                    .append(overlay.system().trim());
        }
        return out.toString();
    }

    /**
     * 节点出参 Schema：优先 DB 节点 outputSchema，否则 {@link CaseAnalysisNodeContracts}。
     */
    public Map<String, Object> outputSchema(String nodeCode, String causeCode, String causeName) {
        NodePrompt node = resolveNode(nodeCode, causeCode, causeName);
        return resolveSchema(nodeCode, node);
    }

    private static Map<String, Object> resolveSchema(String nodeCode, NodePrompt node) {
        if (node != null && node.outputSchema() != null && !node.outputSchema().isEmpty()) {
            return node.outputSchema();
        }
        return CaseAnalysisNodeContracts.outputSchema(nodeCode);
    }

    private String appendSchemaConstraint(String nodeCode, String base, Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return withFactStrengthRule(nodeCode, base == null ? "" : base);
        }
        String schemaJson;
        try {
            schemaJson = objectMapper.writeValueAsString(schema);
        } catch (Exception e) {
            log.warn("序列化 outputSchema 失败：{}", e.getMessage());
            return withFactStrengthRule(nodeCode, base == null ? "" : base);
        }
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(base)) {
            sb.append(base.trim());
            sb.append('\n');
        }
        sb.append(SCHEMA_PREFIX).append(schemaJson);
        return withFactStrengthRule(nodeCode, sb.toString());
    }

    private static String withFactStrengthRule(String nodeCode, String prompt) {
        if (nodeCode == null || !nodeCode.matches("P0[3-9]|P1[01]")) {
            return prompt;
        }
        String body = prompt == null ? "" : prompt.trim();
        if (body.contains("【事实强度措辞】")) {
            return body;
        }
        return body + "\n\n" + com.moonligh.caseanalysis.service.p01p02.FactStrengthPhrase.PROMPT_RULE;
    }

    private NodePrompt resolveGlobalP00() {
        Map<String, Map<String, NodePrompt>> snap = cache.get();
        // 兼容：全局包仍可提供默认 P00
        return snap.getOrDefault("WF_P00", Map.of()).get("P00");
    }

    private NodePrompt resolveNode(String nodeCode, String causeCode, String causeName) {
        if (!StringUtils.hasText(nodeCode)) {
            return null;
        }
        String route = routeByCause(causeCode, causeName);
        String workflow = workflowForRoute(route);
        Map<String, Map<String, NodePrompt>> snap = cache.get();
        Map<String, NodePrompt> nodes = snap.getOrDefault(workflow, Map.of());
        if ("P00".equals(nodeCode)) {
            NodePrompt packP00 = nodes.get("P00");
            return packP00 != null ? packP00 : resolveGlobalP00();
        }
        NodePrompt hit = nodes.get(nodeCode);
        if (hit != null) {
            return hit;
        }
        if (nodeCode.compareTo("P04") < 0) {
            return snap.getOrDefault("WF_PRE", Map.of()).get(nodeCode);
        }
        return null;
    }

    /** 与 admin {@code CaseAnalysisPromptAdminService#routeByCause} 一致。 */
    public static String routeByCause(String causeCode, String causeName) {
        String text = ((causeCode == null ? "" : causeCode) + " " + (causeName == null ? "" : causeName))
                .toLowerCase(Locale.ROOT);
        String raw = (causeName == null ? "" : causeName) + (causeCode == null ? "" : causeCode);
        if (raw.contains("合同")
                || text.contains("contract")
                || raw.contains("买卖")
                || raw.contains("租赁")
                || raw.contains("借款")
                || raw.contains("借贷")) {
            return "CONTRACT";
        }
        if (raw.contains("侵权")
                || text.contains("tort")
                || raw.contains("损害")
                || raw.contains("人身")
                || raw.contains("交通事故")
                || raw.contains("产品责任")) {
            return "TORT";
        }
        // 海事海商：预留，当前未启用专属包 → 走兜底
        return "FALLBACK";
    }

    /** 案由包：CONTRACT / TORT / FALLBACK → 对应 Skill 包（含完整 P01–P11）。 */
    public static String workflowForRoute(String route) {
        return switch (route == null ? "FALLBACK" : route) {
            case "CONTRACT" -> "WF_CONTRACT";
            case "TORT" -> "WF_TORT";
            default -> "WF_FALLBACK";
        };
    }

    /** @deprecated 使用 {@link #workflowForRoute(String)}；保留兼容旧调用。 */
    public static String workflowForNode(String nodeCode, String route) {
        if ("P00".equals(nodeCode)) {
            return "WF_P00";
        }
        if (CaseAnalysisPromptNodes.isMaterialAlias(nodeCode)) {
            return CaseAnalysisPromptNodes.WF_MATERIAL;
        }
        if (DocumentDraftPromptNodes.isDraftAlias(nodeCode)) {
            return DocumentDraftPromptNodes.WF_DOCUMENT_DRAFT;
        }
        if (DocumentDraftPromptNodes.isTemplateAlias(nodeCode)) {
            return DocumentDraftPromptNodes.WF_DOCUMENT_TEMPLATE;
        }
        if (DocumentDraftPromptNodes.isDocumentOcrAlias(nodeCode)) {
            return DocumentDraftPromptNodes.WF_DOCUMENT_OCR;
        }
        return workflowForRoute(route);
    }

    /** 从库重载 Prompt 缓存（启动时调用；改库后请调 /legal-ai/infra/catalog/refresh）。 */
    public void refresh() {
        if (jdbc == null) {
            return;
        }
        try {
            Map<String, Map<String, NodePrompt>> next = loadFromAgentVersions();
            if (next.isEmpty()) {
                next = loadFromPackVersions();
            }
            applySnapshot(next);
            fallbackCatalog.refresh();
            log.debug("案情分析 Prompt 缓存已刷新，工作流数={}", next.size());
        } catch (Exception e) {
            log.warn("案情分析 Prompt 刷新失败，保留旧缓存：{}", e.getMessage());
        }
    }

    /** 替换内存快照（refresh 与单测共用）。 */
    public void applySnapshot(Map<String, Map<String, NodePrompt>> next) {
        cache.set(next == null ? Map.of() : Collections.unmodifiableMap(next));
    }

    /**
     * 材料识别/整理：只读 {@code WF_MATERIAL} 生效稿，不拼 P00、不拼案情 JSON Schema。
     * 库无该 alias 时回落 {@code legal_prompt_fallback}。
     */
    public String materialPrompt(String alias) {
        String code = StringUtils.hasText(alias) ? alias : CaseAnalysisPromptNodes.OCR_DEFAULT;
        NodePrompt hit = materialNode(code);
        if (hit != null && StringUtils.hasText(hit.system())) {
            return hit.system().trim();
        }
        return tableFallback("material", code);
    }

    /**
     * 材料 user 模版渲染：读 {@code WF_MATERIAL} 节点 {@code userTemplate} 或 user-only Agent 的 {@code roleTask}。
     */
    public String materialUserPrompt(String userAlias, Map<String, String> vars) {
        if (!StringUtils.hasText(userAlias)) {
            return "";
        }
        NodePrompt node = materialNode(userAlias.trim());
        String template = resolveUserTemplate(node);
        if (!StringUtils.hasText(template)) {
            if (properties.isProductionStrict()) {
                throw new PromptNotPublishedException(CaseAnalysisPromptNodes.WF_MATERIAL, userAlias);
            }
            template = tableFallback("material", userAlias);
        }
        if (!StringUtils.hasText(template)) {
            return "";
        }
        List<String> keys = node == null || node.inputKeys() == null ? List.of() : node.inputKeys();
        return PromptTemplateRenderer.render(template, vars, keys);
    }

    /**
     * 材料链路不可变快照：system + user + 版本与哈希；生产 strict 缺稿 fail-fast。
     */
    public PromptSnapshot materialSnapshot(String systemAlias, String userAlias, Map<String, String> vars) {
        String sysCode = StringUtils.hasText(systemAlias) ? systemAlias : CaseAnalysisPromptNodes.OCR_DEFAULT;
        NodePrompt sysNode = materialNode(sysCode);
        String system = resolveMaterialSystem(sysCode, sysNode);
        if (properties.isProductionStrict() && !StringUtils.hasText(system)) {
            throw new PromptNotPublishedException(CaseAnalysisPromptNodes.WF_MATERIAL, sysCode);
        }
        if (!StringUtils.hasText(system)) {
            system = tableFallback("material", sysCode);
        }
        NodePrompt userNode = StringUtils.hasText(userAlias) ? materialNode(userAlias.trim()) : null;
        String user = StringUtils.hasText(userAlias) ? materialUserPrompt(userAlias, vars) : "";
        String hash = PromptTemplateRenderer.sha256Hex(system, user);
        return new PromptSnapshot(
                CaseAnalysisPromptNodes.WF_MATERIAL,
                sysCode,
                sysNode == null ? "" : nullToEmpty(sysNode.versionNo()),
                hash,
                system == null ? "" : system.trim(),
                user,
                sysNode == null ? null : sysNode.modelId(),
                sysNode == null ? null : sysNode.publishedAt(),
                userAlias == null ? "" : userAlias,
                userNode == null ? "" : nullToEmpty(userNode.versionNo()));
    }

    private NodePrompt materialNode(String alias) {
        if (!StringUtils.hasText(alias)) {
            return null;
        }
        return cache.get().getOrDefault(CaseAnalysisPromptNodes.WF_MATERIAL, Map.of()).get(alias.trim());
    }

    private String resolveMaterialSystem(String alias, NodePrompt node) {
        if (node != null && StringUtils.hasText(node.system())) {
            return node.system().trim();
        }
        return "";
    }

    private static String resolveUserTemplate(NodePrompt node) {
        if (node == null) {
            return "";
        }
        if (StringUtils.hasText(node.userTemplate())) {
            return node.userTemplate().trim();
        }
        if (StringUtils.hasText(node.system())) {
            return node.system().trim();
        }
        return "";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * 文书起草 system：生效节点分段（不含模版）；缺则 {@code legal_prompt_fallback}。
     */
    public String documentDraftSystem(Integer documentType) {
        NodePrompt hit = documentDraftNode(documentType);
        if (hit != null && StringUtils.hasText(hit.system())) {
            return hit.system().trim();
        }
        return tableFallback(DocumentDraftPromptNodes.DOMAIN, DocumentDraftPromptNodes.aliasForDocumentType(documentType));
    }

    /**
     * 文书模版正文：独立模版包 {@code WF_DOCUMENT_TEMPLATE} 生效节点的 {@code templateBody}；
     * 空则 {@code legal_prompt_fallback}（domain=document_template）；再空由调用方回落 MinIO/classpath。
     */
    public String documentDraftTemplate(Integer documentType) {
        String alias = DocumentDraftPromptNodes.templateAliasForDocumentType(documentType);
        NodePrompt hit = documentTemplateNode(documentType);
        if (hit != null && StringUtils.hasText(hit.templateBody())) {
            return hit.templateBody().trim();
        }
        String fb = fallbackCatalog.get(DocumentDraftPromptNodes.TEMPLATE_DOMAIN, alias);
        if (StringUtils.hasText(fb)) {
            return fb.trim();
        }
        return "";
    }

    /**
     * 文书起草 OCR：按文书类型读 {@code WF_DOCUMENT_OCR} / OC1–OC7；缺则 {@code legal_prompt_fallback}。
     * 与案情分析版面 OCR（{@code WF_MATERIAL}）独立。
     */
    public String documentOcrPrompt(Integer documentType) {
        String alias = DocumentDraftPromptNodes.ocrAliasForDocumentType(documentType);
        NodePrompt hit = cache.get().getOrDefault(DocumentDraftPromptNodes.WF_DOCUMENT_OCR, Map.of()).get(alias);
        if (hit != null && StringUtils.hasText(hit.system())) {
            return hit.system().trim();
        }
        return tableFallback(DocumentDraftPromptNodes.OCR_DOMAIN, alias);
    }

    /**
     * 共享 LLM 提示词：读 {@code WF_SHARED} 生效稿；缺则 {@code legal_prompt_fallback} domain=shared。
     * 正文不在 Java 中。
     */
    public String sharedPrompt(String alias) {
        String code = StringUtils.hasText(alias) ? alias.trim() : "";
        if (!StringUtils.hasText(code)) {
            return "";
        }
        NodePrompt hit = cache.get().getOrDefault(SharedLlmPromptNodes.WF_SHARED, Map.of()).get(code);
        if (hit != null && StringUtils.hasText(hit.system())) {
            return hit.system().trim();
        }
        return tableFallback(SharedLlmPromptNodes.DOMAIN, code);
    }

    /**
     * 共享提示词模版替换：占位符 {@code {{key}}}。
     */
    public String sharedPrompt(String alias, Map<String, String> vars) {
        String text = sharedPrompt(alias);
        if (!StringUtils.hasText(text) || vars == null || vars.isEmpty()) {
            return text;
        }
        String out = text;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            String placeholder = "{{" + e.getKey() + "}}";
            out = out.replace(placeholder, e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }

    private NodePrompt documentDraftNode(Integer documentType) {
        String alias = DocumentDraftPromptNodes.aliasForDocumentType(documentType);
        return cache.get().getOrDefault(DocumentDraftPromptNodes.WF_DOCUMENT_DRAFT, Map.of()).get(alias);
    }

    private NodePrompt documentTemplateNode(Integer documentType) {
        String alias = DocumentDraftPromptNodes.templateAliasForDocumentType(documentType);
        return cache.get().getOrDefault(DocumentDraftPromptNodes.WF_DOCUMENT_TEMPLATE, Map.of()).get(alias);
    }

    private String tableFallback(String domain, String alias) {
        String text = fallbackCatalog.get(domain, alias);
        if (!StringUtils.hasText(text)) {
            log.error("legal_prompt_fallback 缺失 domain={} alias={}", domain, alias);
            return "";
        }
        return text.trim();
    }

    /** 优先：包×Agent 独立 current。 */
    private Map<String, Map<String, NodePrompt>> loadFromAgentVersions() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT workflow_code, alias_code, node_json, version_no, published_at
                    FROM legal_prompt_agent_version
                    WHERE current_flag = 1 AND status = 'PUBLISHED'
                    """);
            if (rows.isEmpty()) {
                return Map.of();
            }
            Map<String, Map<String, Object>> rawMaterial = new HashMap<>();
            for (Map<String, Object> row : rows) {
                if (!CaseAnalysisPromptNodes.WF_MATERIAL.equals(String.valueOf(row.get("workflow_code")))) {
                    continue;
                }
                String alias = String.valueOf(row.get("alias_code"));
                String nodeJson = row.get("node_json") == null ? "" : String.valueOf(row.get("node_json"));
                if (!StringUtils.hasText(nodeJson)) {
                    continue;
                }
                try {
                    Map<String, Object> node =
                            objectMapper.readValue(nodeJson, new TypeReference<Map<String, Object>>() {});
                    rawMaterial.put(alias, node);
                } catch (Exception ignored) {
                    // skip bad json
                }
            }
            Map<String, Map<String, NodePrompt>> next = new HashMap<>();
            for (Map<String, Object> row : rows) {
                String wf = String.valueOf(row.get("workflow_code"));
                String alias = String.valueOf(row.get("alias_code"));
                String nodeJson = row.get("node_json") == null ? "" : String.valueOf(row.get("node_json"));
                if (!StringUtils.hasText(nodeJson)) {
                    continue;
                }
                String versionNo = row.get("version_no") == null ? "" : String.valueOf(row.get("version_no"));
                Instant publishedAt = readPublishedAt(row.get("published_at"));
                try {
                    Map<String, Object> node =
                            objectMapper.readValue(nodeJson, new TypeReference<Map<String, Object>>() {});
                    boolean packOnly = CaseAnalysisPromptNodes.WF_MATERIAL.equals(wf)
                            || CaseAnalysisPromptNodes.isMaterialAlias(alias)
                            || DocumentDraftPromptNodes.WF_DOCUMENT_DRAFT.equals(wf)
                            || DocumentDraftPromptNodes.isDraftAlias(alias)
                            || DocumentDraftPromptNodes.WF_DOCUMENT_TEMPLATE.equals(wf)
                            || DocumentDraftPromptNodes.isTemplateAlias(alias)
                            || DocumentDraftPromptNodes.WF_DOCUMENT_OCR.equals(wf)
                            || DocumentDraftPromptNodes.isDocumentOcrAlias(alias)
                            || SharedLlmPromptNodes.WF_SHARED.equals(wf)
                            || SharedLlmPromptNodes.isSharedAlias(alias);
                    Map<String, Map<String, Object>> rawForInherit =
                            CaseAnalysisPromptNodes.WF_MATERIAL.equals(wf) ? rawMaterial : null;
                    NodePrompt prompt = toNodePrompt(
                            node,
                            packOnly,
                            packOnly ? "" : fixedRule(),
                            versionNo,
                            publishedAt,
                            rawForInherit);
                    if (!shouldCachePublishedNode(wf, prompt)) {
                        log.warn("已发布空正文已忽略，fallback 生效 workflow={} alias={}", wf, alias);
                        continue;
                    }
                    next.computeIfAbsent(wf, k -> new HashMap<>()).put(alias, prompt);
                } catch (Exception e) {
                    log.warn("解析 agent node_json 失败 {}/{}：{}", wf, alias, e.getMessage());
                }
            }
            return next;
        } catch (Exception e) {
            // 表尚未创建时回退整包
            log.debug("legal_prompt_agent_version 不可用，回退包镜像：{}", e.getMessage());
            return Map.of();
        }
    }

    private static Instant readPublishedAt(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Instant instant) {
            return instant;
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        if (v instanceof java.util.Date d) {
            return d.toInstant();
        }
        return null;
    }

    private Map<String, Map<String, NodePrompt>> loadFromPackVersions() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                SELECT workflow_code, nodes_json
                FROM legal_prompt_version
                WHERE current_flag = 1 AND status = 'PUBLISHED'
                """);
        Map<String, Map<String, NodePrompt>> next = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String wf = String.valueOf(row.get("workflow_code"));
            String nodesJson = row.get("nodes_json") == null ? "" : String.valueOf(row.get("nodes_json"));
            next.put(wf, assembleNodes(nodesJson));
        }
        return next;
    }

    private Map<String, NodePrompt> assembleNodes(String nodesJson) {
        if (!StringUtils.hasText(nodesJson)) {
            return Map.of();
        }
        try {
            List<Map<String, Object>> nodes =
                    objectMapper.readValue(nodesJson, new TypeReference<List<Map<String, Object>>>() {});
            Map<String, NodePrompt> out = new HashMap<>();
            for (Map<String, Object> node : nodes) {
                Object code = node.get("code");
                if (code == null) {
                    continue;
                }
                String alias = String.valueOf(code);
                boolean packOnly = CaseAnalysisPromptNodes.isMaterialAlias(alias)
                        || DocumentDraftPromptNodes.isDraftAlias(alias)
                        || DocumentDraftPromptNodes.isTemplateAlias(alias)
                        || DocumentDraftPromptNodes.isDocumentOcrAlias(alias)
                        || SharedLlmPromptNodes.isSharedAlias(alias);
                out.put(alias, toNodePrompt(node, packOnly, packOnly ? "" : fixedRule()));
            }
            return out;
        } catch (Exception e) {
            log.warn("解析 nodes_json 失败：{}", e.getMessage());
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    static NodePrompt toNodePrompt(Map<String, Object> node) {
        return toNodePrompt(node, false, "", "", null, null);
    }

    @SuppressWarnings("unchecked")
    static NodePrompt toNodePrompt(Map<String, Object> node, boolean material, String fixedRule) {
        return toNodePrompt(node, material, fixedRule, "", null, null);
    }

    @SuppressWarnings("unchecked")
    static NodePrompt toNodePrompt(
            Map<String, Object> node,
            boolean material,
            String fixedRule,
            String versionNo,
            Instant publishedAt,
            Map<String, Map<String, Object>> rawMaterialNodes) {
        String system = resolveSystemText(node, material, fixedRule, rawMaterialNodes);
        Map<String, Object> schema = null;
        Object schemaObj = node == null ? null : node.get("outputSchema");
        if (schemaObj instanceof Map<?, ?> m && !m.isEmpty()) {
            schema = (Map<String, Object>) m;
        }
        return new NodePrompt(
                system,
                schema,
                readModelId(node),
                readTemplateBody(node),
                versionNo == null ? "" : versionNo,
                readParentAlias(node),
                readUserTemplate(node),
                readInputKeys(node),
                publishedAt);
    }

    private static String resolveSystemText(
            Map<String, Object> node,
            boolean material,
            String fixedRule,
            Map<String, Map<String, Object>> rawMaterialNodes) {
        if (!material) {
            return assembleSystemPrompt(node, fixedRule);
        }
        String parentAlias = readParentAlias(node);
        if (StringUtils.hasText(parentAlias) && rawMaterialNodes != null) {
            Map<String, Object> parentNode = rawMaterialNodes.get(parentAlias);
            String base = assembleSegmentsOnly(parentNode);
            String delta = readSegmentField(node, "processRules");
            if (!StringUtils.hasText(base)) {
                return delta;
            }
            if (!StringUtils.hasText(delta)) {
                return base.trim();
            }
            return base.trim() + "\n\n" + delta.trim();
        }
        return assembleSegmentsOnly(node);
    }

    private static String readParentAlias(Map<String, Object> node) {
        if (node == null || node.get("parentAlias") == null) {
            return null;
        }
        String s = String.valueOf(node.get("parentAlias")).trim();
        return StringUtils.hasText(s) ? s : null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> readInputKeys(Map<String, Object> node) {
        if (node == null || node.get("inputKeys") == null) {
            return List.of();
        }
        Object keys = node.get("inputKeys");
        if (!(keys instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (item != null && StringUtils.hasText(String.valueOf(item))) {
                out.add(String.valueOf(item).trim());
            }
        }
        return List.copyOf(out);
    }

    private static String readUserTemplate(Map<String, Object> node) {
        String fromSeg = readSegmentField(node, USER_TEMPLATE_KEY);
        return StringUtils.hasText(fromSeg) ? fromSeg : null;
    }

    private static String readSegmentField(Map<String, Object> node, String key) {
        if (node == null) {
            return "";
        }
        Object segsObj = node.get("segments");
        if (!(segsObj instanceof Map<?, ?> segs)) {
            return "";
        }
        Object v = segs.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    @SuppressWarnings("unchecked")
    private static String readTemplateBody(Map<String, Object> node) {
        if (node == null) {
            return null;
        }
        Object segsObj = node.get("segments");
        if (!(segsObj instanceof Map<?, ?> segs)) {
            return null;
        }
        Object v = segs.get(TEMPLATE_BODY_KEY);
        if (v == null) {
            return null;
        }
        String text = String.valueOf(v).trim();
        return StringUtils.hasText(text) ? text : null;
    }

    private static Long readModelId(Map<String, Object> node) {
        if (node == null || node.get("modelId") == null) {
            return null;
        }
        try {
            String s = String.valueOf(node.get("modelId")).trim();
            if (s.isEmpty() || "null".equalsIgnoreCase(s) || "global".equalsIgnoreCase(s)) {
                return null;
            }
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 节点指定的模型；null 表示跟随全局该类型默认。
     */
    public Long modelId(String nodeCode, String causeCode, String causeName) {
        NodePrompt node = resolveNode(nodeCode, causeCode, causeName);
        return node == null ? null : node.modelId();
    }

    private String fixedRule() {
        return fallbackCatalog.get("global", "FIXED_RULE");
    }

    static boolean shouldCachePublishedNode(String workflowCode, NodePrompt prompt) {
        if (prompt == null) {
            return false;
        }
        if (!isDocumentWorkflow(workflowCode)) {
            return true;
        }
        boolean hasSystem = StringUtils.hasText(prompt.system());
        boolean hasTemplate = StringUtils.hasText(prompt.templateBody());
        return hasSystem || hasTemplate;
    }

    static boolean isDocumentWorkflow(String workflowCode) {
        return DocumentDraftPromptNodes.WF_DOCUMENT_DRAFT.equals(workflowCode)
                || DocumentDraftPromptNodes.WF_DOCUMENT_TEMPLATE.equals(workflowCode)
                || DocumentDraftPromptNodes.WF_DOCUMENT_OCR.equals(workflowCode);
    }

    static String assembleSystemPrompt(Map<String, Object> node, String fixedRule) {
        String segs = assembleSegmentsOnly(node);
        if (!StringUtils.hasText(segs)) {
            return StringUtils.hasText(fixedRule) ? fixedRule.trim() : "";
        }
        if (!StringUtils.hasText(fixedRule)) {
            return segs.trim();
        }
        return segs.trim() + "\n" + fixedRule.trim();
    }

    static String assembleSegmentsOnly(Map<String, Object> node) {
        if (node == null) {
            return "";
        }
        Object segsObj = node.get("segments");
        StringBuilder sb = new StringBuilder();
        if (segsObj instanceof Map<?, ?> segs) {
            for (String key : SEGMENT_KEYS) {
                if (TEMPLATE_BODY_KEY.equals(key)) {
                    continue;
                }
                Object v = segs.get(key);
                if (v != null && String.valueOf(v).trim().length() > 0) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(String.valueOf(v).trim());
                }
            }
        }
        return sb.toString();
    }

    /** 缓存中的节点 Prompt：已组装 system（不含 Schema 段）+ 可选 DB outputSchema + 可选模型覆盖。 */
    public record NodePrompt(
            String system,
            Map<String, Object> outputSchema,
            Long modelId,
            String templateBody,
            String versionNo,
            String parentAlias,
            String userTemplate,
            List<String> inputKeys,
            Instant publishedAt) {

        public NodePrompt(String system, Map<String, Object> outputSchema) {
            this(system, outputSchema, null, null, "", null, null, List.of(), null);
        }

        public NodePrompt(String system, Map<String, Object> outputSchema, Long modelId) {
            this(system, outputSchema, modelId, null, "", null, null, List.of(), null);
        }

        public NodePrompt(String system, Map<String, Object> outputSchema, Long modelId, String templateBody) {
            this(system, outputSchema, modelId, templateBody, "", null, null, List.of(), null);
        }
    }
}
