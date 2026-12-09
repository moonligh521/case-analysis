package com.moonligh.caseanalysis.analysis.execution;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 执行事实双写/切读开关。关闭写入不影响 P00–P11 业务链与 P11SafetyGate。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.execution")
public class ExecutionObservabilityProperties {

    /** 双写 Trace/Run/Span/Tool/Quality */
    private boolean writeEnabled = true;

    /** 后台/调试查询读新表 */
    private boolean readEnabled = true;

    /** 使用 MySQL 租约调度器；false 时回退进程内实现 */
    private boolean persistentScheduler = true;

    /** 执行前必须冻结 Prompt manifest；缺清单时记录 WARN，不阻断主链 */
    private boolean manifestEnforcement = true;

    private String defaultTenantId = "demo-tenant";
}
