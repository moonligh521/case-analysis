package com.moonligh.caseanalysis.infra.caprompt;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 案情分析 Prompt 中台（legal_admin.legal_prompt_*）连接配置。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.case-analysis-prompt")
public class CaseAnalysisPromptProperties {

    /** 是否启用 DB 拉取；关闭时仅用本地 fallback */
    private boolean enabled = true;

    /** JDBC URL，默认可与 pkulaw.account-db 同库 */
    private String url = "";

    private String username = "";

    private String password = "";

    /**
     * 业务 Agent 是否使用后台「生效模型」。
     * <p>与 Prompt 版本正交：改模型不影响 Prompt，改 Prompt 草稿/发布不影响模型。
     */
    private boolean useAdminModel = true;

    /**
     * 生产严格模式：缺已发布提示词时 fail-fast，不使用 {@code legal_prompt_fallback}。
     */
    private boolean productionStrict = false;
}
