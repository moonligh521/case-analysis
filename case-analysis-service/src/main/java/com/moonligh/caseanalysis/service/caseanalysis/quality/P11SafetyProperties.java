package com.moonligh.caseanalysis.service.caseanalysis.quality;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** P11 同步安全门 / 异步审阅开关。 */
@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p11")
public class P11SafetyProperties {

    /** 启用确定性同步安全门（默认开）。 */
    private boolean safetyGateEnabled = true;

    /** 启用异步模型文风审阅（不阻塞页面、不触发 repair）。 */
    private boolean advisoryReviewEnabled = true;

    /** 关键路径禁止阻塞式模型 P11 审计。 */
    private boolean blockModelAuditOnCriticalPath = true;

    /** M6：命题契约写入 P11 后才按 finding 强制阻断；默认观察。 */
    private boolean claimContractEnforce = false;
}
