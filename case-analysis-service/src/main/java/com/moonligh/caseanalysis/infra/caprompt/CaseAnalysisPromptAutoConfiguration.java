package com.moonligh.caseanalysis.infra.caprompt;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 案情分析 Prompt 中台自动配置。
 */
@Configuration
@EnableConfigurationProperties(CaseAnalysisPromptProperties.class)
public class CaseAnalysisPromptAutoConfiguration {
}
