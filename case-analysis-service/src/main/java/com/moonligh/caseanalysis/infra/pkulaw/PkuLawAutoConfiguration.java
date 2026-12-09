package com.moonligh.caseanalysis.infra.pkulaw;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 北大法宝 MCP 自动配置。
 */
@Configuration
@EnableConfigurationProperties(PkuLawProperties.class)
public class PkuLawAutoConfiguration {
}
