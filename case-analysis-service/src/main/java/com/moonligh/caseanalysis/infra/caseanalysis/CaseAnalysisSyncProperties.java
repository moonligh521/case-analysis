package com.moonligh.caseanalysis.infra.caseanalysis;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 案情同步（P02）附件包预算与兼容开关。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.case-analysis.sync")
public class CaseAnalysisSyncProperties {

    /** 用户输入总字符预算（含附件包） */
    private int userBudgetChars = 8000;

    /** 案情概要预留字符数 */
    private int summaryReserveChars = 2000;

    /** 单附件包最低字符配额 */
    private int perPackMinChars = 400;

    /** 关键片段预留比例（相对包配额） */
    private double criticalReserveRatio = 0.25;

    /** 是否允许回退使用原始 attachmentTexts */
    private boolean allowRawAttachmentTexts = false;

    /**
     * 关闭=P02 仍走 {@code rebuildSyncPack}；打开=只接受已确认 MaterialArtifact revision。
     * 默认关闭，避免未写入材料目录的现场会话在迁移中途失败。
     */
    private boolean materialSpiEnabled = false;

    /** 打开 materialSpi 时同时计算旧路径与 MaterialArtifactQuery 的 P02 来源账本并打日志。 */
    private boolean materialSpiDualRead = true;
}
