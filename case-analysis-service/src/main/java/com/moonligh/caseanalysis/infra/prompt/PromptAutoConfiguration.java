package com.moonligh.caseanalysis.infra.prompt;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 启用提示词配置绑定。
 */
@Configuration
@EnableConfigurationProperties(PromptProperties.class)
public class PromptAutoConfiguration {
}
