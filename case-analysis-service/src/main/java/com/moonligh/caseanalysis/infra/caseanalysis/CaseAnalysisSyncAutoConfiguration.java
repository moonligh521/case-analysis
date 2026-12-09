package com.moonligh.caseanalysis.infra.caseanalysis;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CaseAnalysisSyncProperties.class)
public class CaseAnalysisSyncAutoConfiguration {
}
