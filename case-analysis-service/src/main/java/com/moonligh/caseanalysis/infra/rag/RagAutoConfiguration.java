package com.moonligh.caseanalysis.infra.rag;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 只读检索自动配置。
 */
@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class RagAutoConfiguration {
}
