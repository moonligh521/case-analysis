package com.moonligh.caseanalysis.infra.caseanalysis;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.case-analysis.closure")
public class CaseAnalysisClosureProperties {

    /** 启用 ResultTabRevision 投影字段写入 resultsMeta。 */
    private boolean resultRevisionEnabled = true;

    /** 启用 AttachmentEvidenceRecord 账本。 */
    private boolean attachmentEvidenceRecordEnabled = true;

    /** 启用 CaseAnalysisRepairJob 生命周期（替代字符串 upstreamRepairStatus 判终态）。 */
    private boolean repairJobEnabled = true;

    /** P03 案情梳理阶段超时（秒）；0 表示不限制。 */
    private int p03TimeoutSeconds = 180;

    /** P11 质检 LLM 超时（秒）。 */
    private int p11TimeoutSeconds = 45;

    /** 五成果并行单轮超时（秒）。 */
    private int resultTabsTimeoutSeconds = 180;

    /** 完整链路墙钟预算（秒）；E2E 告警用。 */
    private int sessionWallClockSeconds = 600;
}
