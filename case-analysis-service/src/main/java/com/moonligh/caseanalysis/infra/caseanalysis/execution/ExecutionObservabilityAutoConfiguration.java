package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ExecutionObservabilityProperties.class)
public class ExecutionObservabilityAutoConfiguration {
}
