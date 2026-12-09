package com.moonligh.caseanalysis.infrastructure.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "legal-ai.platform.execution")
public class PlatformExecutionProperties {

    /** 关闭后停止平台表双写；案情完全回到旧运行记录。 */
    private boolean writeEnabled = true;

    /** 关闭后禁止统一查询读平台表。 */
    private boolean readEnabled = true;

    /** 案情影子对比：同时读旧表与平台表，只记差异不改业务。 */
    private boolean shadowCompareEnabled = true;

    /** 案情主读来源：LEGACY 或 PLATFORM；切读后仍可用 shadow 回退。 */
    private String primaryReadSource = "LEGACY";

    public boolean isWriteEnabled() {
        return writeEnabled;
    }

    public void setWriteEnabled(boolean writeEnabled) {
        this.writeEnabled = writeEnabled;
    }

    public boolean isReadEnabled() {
        return readEnabled;
    }

    public void setReadEnabled(boolean readEnabled) {
        this.readEnabled = readEnabled;
    }

    public boolean isShadowCompareEnabled() {
        return shadowCompareEnabled;
    }

    public void setShadowCompareEnabled(boolean shadowCompareEnabled) {
        this.shadowCompareEnabled = shadowCompareEnabled;
    }

    public String getPrimaryReadSource() {
        return primaryReadSource;
    }

    public void setPrimaryReadSource(String primaryReadSource) {
        this.primaryReadSource = primaryReadSource == null || primaryReadSource.isBlank()
                ? "LEGACY"
                : primaryReadSource.trim().toUpperCase();
    }

    public boolean primaryIsPlatform() {
        return "PLATFORM".equalsIgnoreCase(getPrimaryReadSource());
    }
}
