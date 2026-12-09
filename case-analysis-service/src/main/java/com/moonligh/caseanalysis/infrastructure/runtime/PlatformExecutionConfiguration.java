package com.moonligh.caseanalysis.infrastructure.runtime;

import com.moonligh.consult.framework.runtime.evaluation.EvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewPort;
import com.moonligh.consult.framework.runtime.evaluation.InMemoryEvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.InMemoryHumanReviewPort;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.InMemoryExecutionTracePort;
import com.moonligh.consult.framework.runtime.governance.InMemoryReleaseGovernance;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.caseanalysis.infrastructure.runtime.jdbc.JdbcEvaluationPort;
import com.moonligh.caseanalysis.infrastructure.runtime.jdbc.JdbcExecutionTracePort;
import com.moonligh.caseanalysis.infrastructure.runtime.jdbc.JdbcHumanReviewPort;
import com.moonligh.caseanalysis.infrastructure.runtime.jdbc.JdbcQualityFindingPort;
import com.moonligh.caseanalysis.infrastructure.runtime.jdbc.JdbcReleaseGovernance;
import com.moonligh.consult.framework.runtime.quality.InMemoryQualityFindingPort;
import com.moonligh.consult.framework.runtime.quality.QualityFindingPort;
import com.moonligh.consult.framework.runtime.tools.InMemoryToolAuthorizationPort;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorizationPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableConfigurationProperties({
    PlatformExecutionProperties.class,
    PlatformEvaluationProperties.class,
    PlatformGovernanceProperties.class
})
public class PlatformExecutionConfiguration {

    @Bean(name = "platformObservationExecutor")
    public ThreadPoolTaskExecutor platformObservationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("platform-obs-");
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(2048);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
        return executor;
    }

    @Bean
    @ConditionalOnBean(JdbcTemplate.class)
    @ConditionalOnMissingBean(ExecutionTracePort.class)
    public ExecutionTracePort jdbcExecutionTracePort(JdbcTemplate jdbcTemplate) {
        return new JdbcExecutionTracePort(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(ExecutionTracePort.class)
    public ExecutionTracePort inMemoryExecutionTracePort() {
        return new InMemoryExecutionTracePort();
    }

    @Bean
    @ConditionalOnMissingBean(com.moonligh.consult.framework.runtime.execution.ExecutionContextPropagator.class)
    public com.moonligh.consult.framework.runtime.execution.ExecutionContextPropagator executionContextPropagator() {
        return new com.moonligh.consult.framework.runtime.execution.ThreadLocalExecutionContextPropagator();
    }

    @Bean
    @ConditionalOnBean(JdbcTemplate.class)
    @ConditionalOnMissingBean(QualityFindingPort.class)
    public QualityFindingPort jdbcQualityFindingPort(JdbcTemplate jdbcTemplate) {
        return new JdbcQualityFindingPort(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(QualityFindingPort.class)
    public QualityFindingPort inMemoryQualityFindingPort() {
        return new InMemoryQualityFindingPort();
    }

    @Bean
    @ConditionalOnBean(JdbcTemplate.class)
    @ConditionalOnMissingBean(EvaluationPort.class)
    public EvaluationPort jdbcEvaluationPort(JdbcTemplate jdbcTemplate) {
        return new JdbcEvaluationPort(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(EvaluationPort.class)
    public EvaluationPort inMemoryEvaluationPort() {
        return new InMemoryEvaluationPort();
    }

    @Bean
    @ConditionalOnBean(JdbcTemplate.class)
    @ConditionalOnMissingBean(HumanReviewPort.class)
    public HumanReviewPort jdbcHumanReviewPort(JdbcTemplate jdbcTemplate) {
        return new JdbcHumanReviewPort(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(HumanReviewPort.class)
    public HumanReviewPort inMemoryHumanReviewPort() {
        return new InMemoryHumanReviewPort();
    }

    @Bean
    @ConditionalOnMissingBean(ReleaseGovernancePort.class)
    public ReleaseGovernancePort releaseGovernancePort(ObjectProvider<JdbcTemplate> jdbcTemplate) {
        JdbcTemplate jdbc = jdbcTemplate.getIfAvailable();
        return jdbc == null ? new InMemoryReleaseGovernance() : new JdbcReleaseGovernance(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean(ToolAuthorizationPort.class)
    public ToolAuthorizationPort inMemoryToolAuthorizationPort() {
        InMemoryToolAuthorizationPort port = new InMemoryToolAuthorizationPort();
        port.allow("DRAFT_S4", "LEGAL_KNOWLEDGE", "SEARCH");
        port.allow("ANALYSIS_P01", "CASE_ANALYSIS_OCR", "EXTRACT");
        port.allow("ANALYSIS_P04", "CASE_ANALYSIS_RETRIEVAL", "SEARCH");
        port.allow("ANALYSIS_P07", "CASE_ANALYSIS_RETRIEVAL", "SEARCH");
        port.allow("ANALYSIS_QUERY_PLAN", "CASE_ANALYSIS_RETRIEVAL", "SEARCH");
        port.allow("AVATAR_TOOL", "AVATAR_BIZ_READ", "READ");
        port.allow("AVATAR_TOOL", "AVATAR_MESSAGE_SEND", "SEND");
        port.allow("AVATAR_TOOL", "AVATAR_EXTERNAL_TRIGGER", "FIRE");
        return port;
    }
}
