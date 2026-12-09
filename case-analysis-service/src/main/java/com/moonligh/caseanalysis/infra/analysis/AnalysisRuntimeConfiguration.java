package com.moonligh.caseanalysis.infra.analysis;

import com.moonligh.caseanalysis.analysis.CaseAnalysisFacade;
import com.moonligh.caseanalysis.analysis.CaseResultVersionService;
import com.moonligh.caseanalysis.analysis.CaseRunScheduler;
import com.moonligh.caseanalysis.analysis.DefaultFactSourceCoverageGate;
import com.moonligh.caseanalysis.analysis.FactSourceCoverageGate;
import com.moonligh.caseanalysis.analysis.InMemoryCaseResultVersionService;
import com.moonligh.caseanalysis.analysis.InMemoryCaseRunScheduler;
import com.moonligh.caseanalysis.analysis.InMemoryMaterialSummaryService;
import com.moonligh.caseanalysis.analysis.InMemoryRetrievalSnapshotCache;
import com.moonligh.caseanalysis.analysis.MaterialSummaryService;
import com.moonligh.caseanalysis.analysis.RetrievalSnapshotCache;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisArtifactPlatformAdapter;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisEvaluationPlatformAdapter;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisExecutionPlatformAdapter;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisHumanReviewAdapter;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisToolPlatformAdapter;
import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.analysis.execution.P11QualityFindingAdapter;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.JdbcExecutionFactRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.PersistentCaseRunScheduler;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.PromptExecutionManifestResolver;
import com.moonligh.caseanalysis.infrastructure.runtime.PlatformEvaluationProperties;
import com.moonligh.caseanalysis.infrastructure.runtime.PlatformExecutionProperties;
import com.moonligh.caseanalysis.infrastructure.runtime.PlatformGovernanceProperties;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.OcrArtifactService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteArtifactFacade;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteNodeRunFacade;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteResultVersionFacade;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewPort;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.consult.framework.runtime.quality.QualityFindingPort;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorizationPort;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 装配案情分析运行时。文书起草留在独立服务，这里不注册起草门面。 */
@Configuration
public class AnalysisRuntimeConfiguration {

    @Bean
    public CaseAnalysisFacade caseAnalysisFacade(CaseAnalysisOrchestrator orchestrator) {
        return new CaseAnalysisFacadeAdapter(orchestrator);
    }

    @Bean
    public CaseRunScheduler caseRunScheduler(
            ObjectProvider<ExecutionObservabilityProperties> properties,
            ObjectProvider<JdbcExecutionFactRepository> repository) {
        ExecutionObservabilityProperties props = properties.getIfAvailable();
        JdbcExecutionFactRepository repo = repository.getIfAvailable();
        if (props != null && props.isPersistentScheduler() && repo != null) {
            return new PersistentCaseRunScheduler(repo);
        }
        return new InMemoryCaseRunScheduler();
    }

    @Bean
    public CaseAnalysisExecutionPlatformAdapter caseAnalysisExecutionPlatformAdapter(
            ObjectProvider<ExecutionTracePort> executionTracePort,
            @Qualifier("platformObservationExecutor") ObjectProvider<Executor> observationExecutor,
            ObjectProvider<PlatformExecutionProperties> platformProps,
            ObjectProvider<ExecutionObservabilityProperties> executionProps,
            ObjectProvider<ReleaseGovernancePort> governance,
            ObjectProvider<PlatformGovernanceProperties> governanceProps) {
        boolean enabled = platformProps.getIfAvailable(PlatformExecutionProperties::new).isWriteEnabled()
                && executionProps.getIfAvailable(ExecutionObservabilityProperties::new).isWriteEnabled();
        boolean freezeEnabled = governanceProps.getIfAvailable(PlatformGovernanceProperties::new).isWriteEnabled();
        boolean requireBundle =
                governanceProps.getIfAvailable(PlatformGovernanceProperties::new).isRequireBundleForRun();
        return new CaseAnalysisExecutionPlatformAdapter(
                executionTracePort.getIfAvailable(),
                observationExecutor.getIfAvailable(),
                enabled,
                freezeEnabled ? governance.getIfAvailable() : null,
                requireBundle);
    }

    @Bean
    public CaseAnalysisEvaluationPlatformAdapter caseAnalysisEvaluationPlatformAdapter(
            ObjectProvider<EvaluationPort> evaluationPort,
            ObjectProvider<PlatformEvaluationProperties> evaluationProps) {
        boolean enabled = evaluationProps.getIfAvailable(PlatformEvaluationProperties::new).isWriteEnabled();
        return new CaseAnalysisEvaluationPlatformAdapter(evaluationPort.getIfAvailable(), enabled);
    }

    @Bean
    public CaseAnalysisHumanReviewAdapter caseAnalysisHumanReviewAdapter(
            ObjectProvider<HumanReviewPort> reviews,
            ObjectProvider<PlatformEvaluationProperties> evaluationProps) {
        boolean enabled = evaluationProps.getIfAvailable(PlatformEvaluationProperties::new).isWriteEnabled();
        return new CaseAnalysisHumanReviewAdapter(reviews.getIfAvailable(), enabled);
    }

    @Bean
    public CaseAnalysisArtifactPlatformAdapter caseAnalysisArtifactPlatformAdapter(
            ObjectProvider<ExecutionTracePort> executionTracePort,
            ObjectProvider<PlatformExecutionProperties> platformProps) {
        boolean enabled = platformProps.getIfAvailable(PlatformExecutionProperties::new).isWriteEnabled();
        return new CaseAnalysisArtifactPlatformAdapter(executionTracePort.getIfAvailable(), enabled);
    }

    @Bean
    public CaseAnalysisToolPlatformAdapter caseAnalysisToolPlatformAdapter(
            ObjectProvider<ToolAuthorizationPort> tools,
            ObjectProvider<PlatformExecutionProperties> platformProps) {
        boolean enabled = platformProps.getIfAvailable(PlatformExecutionProperties::new).isWriteEnabled();
        return new CaseAnalysisToolPlatformAdapter(tools.getIfAvailable(), enabled);
    }

    @Bean
    public P11QualityFindingAdapter p11QualityFindingAdapter(
            ObjectProvider<QualityFindingPort> qualityFindingPort,
            ObjectProvider<PlatformExecutionProperties> platformProps,
            ObjectProvider<ExecutionObservabilityProperties> executionProps) {
        boolean enabled = platformProps.getIfAvailable(PlatformExecutionProperties::new).isWriteEnabled()
                && executionProps.getIfAvailable(ExecutionObservabilityProperties::new).isWriteEnabled();
        return new P11QualityFindingAdapter(qualityFindingPort.getIfAvailable(), enabled);
    }

    @Bean
    public DualWriteNodeRunFacade dualWriteNodeRunFacade(
            CaseRunScheduler caseRunScheduler,
            ObjectProvider<ExecutionTraceScope> traceScope,
            ObjectProvider<PromptExecutionManifestResolver> manifests,
            ObjectProvider<CaseAnalysisExecutionPlatformAdapter> platformAdapter) {
        return new DualWriteNodeRunFacade(
                caseRunScheduler,
                traceScope.getIfAvailable(),
                manifests.getIfAvailable(),
                platformAdapter.getIfAvailable());
    }

    @Bean
    public CaseResultVersionService caseResultVersionService() {
        return new InMemoryCaseResultVersionService();
    }

    @Bean
    public DualWriteResultVersionFacade dualWriteResultVersionFacade(
            CaseResultVersionService caseResultVersionService) {
        return new DualWriteResultVersionFacade(caseResultVersionService);
    }

    @Bean
    public MaterialSummaryService materialSummaryService(MaterialArtifactQuery materialArtifactQuery) {
        return new InMemoryMaterialSummaryService(materialArtifactQuery);
    }

    @Bean
    public FactSourceCoverageGate factSourceCoverageGate() {
        return new DefaultFactSourceCoverageGate();
    }

    @Bean
    public DualWriteArtifactFacade dualWriteArtifactFacade(
            OcrArtifactService ocrArtifactService,
            MaterialSummaryService materialSummaryService,
            CaseRunScheduler caseRunScheduler,
            ObjectProvider<ExecutionTraceScope> traceScope) {
        DualWriteArtifactFacade facade =
                new DualWriteArtifactFacade(ocrArtifactService, materialSummaryService, caseRunScheduler);
        facade.setTraceScope(traceScope.getIfAvailable());
        return facade;
    }

    @Bean
    public RetrievalSnapshotCache retrievalSnapshotCache() {
        return new InMemoryRetrievalSnapshotCache();
    }
}
