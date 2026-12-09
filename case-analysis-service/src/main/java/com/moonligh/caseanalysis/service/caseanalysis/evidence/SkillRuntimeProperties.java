package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 可插拔 Skills 运行时配置；未启用时绝不产生虚假 SKILL Trace。 */
@Data
@ConfigurationProperties(prefix = "legal-ai.skills")
public class SkillRuntimeProperties {
    private boolean enabled;
    /** 运行时统一 evidence endpoint，例如 http://skill-runtime:8090/v1/evidence */
    private String evidenceUrl = "";
    private String authorization = "";
    private int timeoutSeconds = 15;
}
