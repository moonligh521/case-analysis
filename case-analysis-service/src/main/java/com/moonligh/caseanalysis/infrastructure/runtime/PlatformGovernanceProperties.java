package com.moonligh.caseanalysis.infrastructure.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "legal-ai.platform.governance")
public class PlatformGovernanceProperties {

    /** 关闭后案情观测不再冻结 ReleaseBundle；管理端仍可读写治理表。 */
    private boolean writeEnabled = true;

    /**
     * true：新 Run 必须冻结到 PUBLISHED/CANARY Bundle，否则拒绝开跑。
     * 本地/测试默认 false，避免空 Bundle 目录阻断业务。
     */
    private boolean requireBundleForRun = false;

    public boolean isWriteEnabled() {
        return writeEnabled;
    }

    public void setWriteEnabled(boolean writeEnabled) {
        this.writeEnabled = writeEnabled;
    }

    public boolean isRequireBundleForRun() {
        return requireBundleForRun;
    }

    public void setRequireBundleForRun(boolean requireBundleForRun) {
        this.requireBundleForRun = requireBundleForRun;
    }
}
