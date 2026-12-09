package com.moonligh.caseanalysis.infra.caeval;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * 案情分析旁路评测自动配置。
 */
@Configuration
@EnableConfigurationProperties(CaseAnalysisEvalProperties.class)
@Import(CaseAnalysisEvalInfrastructureConfiguration.class)
public class CaseAnalysisEvalAutoConfiguration {}
