package com.moonligh.caseanalysis.infra.llmusage;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * token 消耗记录自动配置。
 */
@Configuration
@EnableConfigurationProperties(LlmUsageProperties.class)
public class LlmUsageAutoConfiguration {
}
