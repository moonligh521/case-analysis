package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p04")
public class P04RootCauseProperties {

    /** 根治路径：本地画像+法源快照，正常合同零在线 MCP。 */
    private boolean rootCausePathEnabled = true;

    /** 影子对比旧路径（不切换用户输出）。 */
    private boolean shadowCompareEnabled = false;

    /** 同步路径 LLM 猜条号（默认关闭；仅旧路径/专项兼容）。 */
    private boolean llmArticleSuggestEnabled = false;

    /** 专项研究猜条号入口。 */
    private boolean specialResearchArticleSuggestEnabled = false;

    /** 后台法源目录同步任务。 */
    private boolean authorityCatalogSyncEnabled = false;
}
