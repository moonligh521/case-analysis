package com.moonligh.caseanalysis.infrastructure.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "legal-ai.platform.evaluation")
public class PlatformEvaluationProperties {

    /** 关闭后停止平台评测/审核双写；旧 legal_eval_* 查询不受影响。 */
    private boolean writeEnabled = true;

    public boolean isWriteEnabled() {
        return writeEnabled;
    }

    public void setWriteEnabled(boolean writeEnabled) {
        this.writeEnabled = writeEnabled;
    }
}
