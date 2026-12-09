package com.moonligh.caseanalysis.infra.caeval;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 案情分析旁路评测（写入 legal_admin.legal_eval_*）。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.case-analysis-eval")
public class CaseAnalysisEvalProperties {

    /** 是否启用旁路评测落库 */
    private boolean enabled = true;

    /** 生成记录后是否立即 AI 打分 */
    private boolean runAi = true;

    /** 旁路 AI 打分并发（独立线程池，不与主链路/OCR 共用 DashScope 连接池） */
    private int aiConcurrency = 1;

    /** 旁路打分任务队列上限；满则丢弃并 warn，不反压主链路 */
    private int aiQueueCapacity = 32;

    /** 旁路打分 HTTP 读超时（秒），可长于主链路 LLM */
    private int aiReadTimeoutSeconds = 300;

    /** 旁路打分专用模型（百炼 compatible-mode 模型名）；空则与案情分析生效模型一致 */
    private String aiModel = "deepseek-v4-flash-0731";

    /** 旁路打分模型 ID（legal_admin.legal_model_config.id）；非空时优先于 aiModel */
    private Long aiModelId;

    /**
     * JDBC；空则回落 case-analysis-prompt 同库配置。
     */
    private String url = "";

    private String username = "";

    private String password = "";
}
