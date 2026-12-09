package com.moonligh.caseanalysis.controller.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.CaseAnalysisApplication;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.P03NarrativeCacheRepository;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.MaterialSelection;
import com.moonligh.caseanalysis.material.PersistentMaterialCatalog;
import com.moonligh.caseanalysis.infra.health.InfraConnectivityRunner;
import com.moonligh.caseanalysis.infra.demoauth.DemoAuthInterceptor;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.agent.QualityGuardAgent;
import com.moonligh.caseanalysis.service.caseanalysis.agent.P03NarrativeAgent;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisResultComposite;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisStageRunner;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisPipelineConfiguration;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.DisputeStage;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.OrganizeStage;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import java.util.ArrayList;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@SpringBootTest(
        classes = CaseAnalysisApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.url=jdbc:h2:mem:production-beans;MODE=MySQL;DB_CLOSE_DELAY=-1",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.sql.init.mode=never",
            "spring.task.scheduling.enabled=false",
            "legal-ai.skills.enabled=false",
            "legal-ai.case-analysis.quality.enforcement-mode=OBSERVE",
            "legal-ai.case-analysis.closure.repair-job-enabled=false"
        })
class CaseAnalysisCasesNextStepIntegrationTest {
    @MockitoBean AttachmentService attachmentService;
    @MockitoBean InfraConnectivityRunner infraConnectivityRunner;
    @MockitoBean DualPathLegalRagService dualPathLegalRagService;
    @MockitoBean QualityGuardAgent qualityGuardAgent;
    @MockitoBean P03NarrativeAgent p03NarrativeAgent;
    @MockitoBean PersistentMaterialCatalog materialArtifactQuery;
    @MockitoBean MaterialFactQuery materialFactQuery;
    @MockitoBean P03NarrativeCacheRepository p03NarrativeCacheRepository;
    @MockitoBean DemoAuthInterceptor demoAuthInterceptor;
    @MockitoBean(name = CaseAnalysisPipelineConfiguration.STAGE_ASYNC_EXECUTOR)
    ExecutorService stageAsyncExecutor;
    @Autowired OrganizeStage organizeStage;
    @Autowired DisputeStage disputeStage;
    @Autowired CaseAnalysisResultComposite resultComposite;
    @Autowired CaseAnalysisOrchestrator orchestrator;
    @Autowired CaseAnalysisStageRunner stageRunner;
    @Autowired CaseAnalysisSessionRepository repository;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @BeforeEach
    void prepareRepository() throws Exception {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS legal_case_analysis_session (
                  session_id VARCHAR(64) PRIMARY KEY, title VARCHAR(255), step INT, status INT,
                  organize_rev VARCHAR(64), dispute_rev VARCHAR(64), results_organize_rev VARCHAR(64),
                  results_dispute_rev VARCHAR(64), retrieval_run_id VARCHAR(128), error_message VARCHAR(1000),
                  snapshot_json CLOB NOT NULL, row_version INT NOT NULL, create_dt TIMESTAMP, update_dt TIMESTAMP)
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS legal_case_analysis_action (
                  session_id VARCHAR(64) NOT NULL, action_id VARCHAR(128) NOT NULL,
                  revision BIGINT NOT NULL, action VARCHAR(32) NOT NULL,
                  payload_fingerprint VARCHAR(64) NOT NULL, status VARCHAR(16) NOT NULL,
                  response_json CLOB NOT NULL, error_code VARCHAR(64), error_message VARCHAR(1000),
                  create_dt TIMESTAMP NOT NULL, update_dt TIMESTAMP NOT NULL,
                  expire_dt TIMESTAMP NOT NULL, PRIMARY KEY(session_id, action_id))
                """);
        jdbc.update("DELETE FROM legal_case_analysis_session");
        jdbc.update("DELETE FROM legal_case_analysis_action");
        when(dualPathLegalRagService.searchStatutesDual(anyString(), anyList())).thenReturn(List.of());
        when(dualPathLegalRagService.searchCasesDual(
                anyString(), anyList(), any(CaseAnalysisSessionDocument.class))).thenReturn(List.of());
        when(qualityGuardAgent.run(anyString(), any(), any(), anyList())).thenReturn("{}");
        when(p03NarrativeAgent.run(anyString(), any())).thenThrow(new IllegalStateException("frozen fallback"));
        when(p03NarrativeCacheRepository.findValid(anyString(), any())).thenReturn(Optional.empty());
        when(demoAuthInterceptor.preHandle(any(), any(), any())).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(stageAsyncExecutor).execute(any(Runnable.class));
    }

    @Test
    void nextStepGraphUsesConcreteProductionStagesAndComposite() {
        assertInstanceOf(OrganizeStage.class, organizeStage);
        assertInstanceOf(DisputeStage.class, disputeStage);
        assertInstanceOf(CaseAnalysisResultComposite.class, resultComposite);
        assertNotNull(orchestrator);
        @SuppressWarnings("unchecked")
        Map<Object, Object> stages = (Map<Object, Object>) ReflectionTestUtils.getField(stageRunner, "stages");
        assertNotNull(stages);
        org.junit.jupiter.api.Assertions.assertTrue(
                stages.values().stream().anyMatch(OrganizeStage.class::isInstance));
        org.junit.jupiter.api.Assertions.assertTrue(
                stages.values().stream().anyMatch(DisputeStage.class::isInstance));
    }

    @Test
    void step3HttpRequestExecutesRealProjectionAndP11Composite() throws Exception {
        String sessionId = repository.create();
        CaseAnalysisSessionDocument doc = step3Ready(sessionId, 7);
        repository.update(doc);

        mvc.perform(post("/legal-ai/cases/next-step")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "sessionId", sessionId,
                                "expectedRevision", 7,
                                "actionId", "production-p11",
                                "action", "STEP3_NEXT"))))
                .andExpect(status().isOk());
        mvc.perform(post("/legal-ai/cases/next-step")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "sessionId", sessionId,
                                "expectedRevision", 7,
                                "actionId", "production-p11",
                                "action", "STEP3_NEXT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        CaseAnalysisSessionDocument stored = repository.findById(sessionId).orElseThrow();
        assertNotNull(stored.getResults());
        assertNotNull(stored.getResults().getJudgment());
        assertNotNull(stored.getResults().getEvidence());
        assertNotNull(stored.getGuard());
        org.junit.jupiter.api.Assertions.assertFalse(stored.getGuard().getIssueItems().isEmpty());
        org.junit.jupiter.api.Assertions.assertFalse(
                new com.moonligh.caseanalysis.service.caseanalysis.quality.PublishEligibilityPolicy()
                        .evaluate(stored.getGuard(), List.of(), null, Map.of()).publishable());
    }

    @Test
    void step2HttpRequestExecutesRealDisputeStageAndCanonicalCompiler() throws Exception {
        String sessionId = repository.create();
        CaseAnalysisSessionDocument doc = step3Ready(sessionId, 5);
        doc.setIssueRevision(0L);
        doc.setAnalysisIssues(List.of());
        doc.setIssueConclusions(List.of());
        doc.setDisputes(List.of());
        doc.setNodeRuns(List.of(NodeRunRecord.builder().runId("p03-run").promptNode("P03")
                .status("SUCCEEDED").qualityStatus("PASSED").build()));
        repository.update(doc);

        mvc.perform(post("/legal-ai/cases/next-step")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "sessionId", sessionId,
                                "expectedRevision", 5,
                                "actionId", "production-p04-p05",
                                "action", "STEP2_NEXT"))))
                .andExpect(status().isOk());

        CaseAnalysisSessionDocument stored = repository.findById(sessionId).orElseThrow();
        org.junit.jupiter.api.Assertions.assertFalse(stored.getAnalysisIssues().isEmpty());
        org.junit.jupiter.api.Assertions.assertFalse(stored.getResearchQuestions().isEmpty());
        org.junit.jupiter.api.Assertions.assertFalse(stored.getIssueConclusions().isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(stored.getIssueConclusions().stream()
                .allMatch(row -> row.getConclusionId() != null));
    }

    @Test
    void step1HttpRequestExecutesRealOrganizeStageAndCanonicalLedger() throws Exception {
        String sessionId = repository.create();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("双方签订采购合同，合同总价1280000元，付款条件尚待证明");
        sync.setAnalysisFocus("合同关系、价款及付款条件");
        sync.setOurRole("原告");
        sync.setGoal("评估付款请求");
        OcrPage ocrPage = new OcrPage(1, OcrStatus.SUCCEEDED, sync.getSummary(), 0.99, List.of(), List.of());
        MaterialArtifact materialArtifact = new MaterialArtifact(
                "material-1", "1",
                new OcrArtifact("material-1", "1", "hash", OcrStatus.SUCCEEDED, List.of(ocrPage), null),
                true, "1", sync.getSummary(), "采购合同.pdf");
        when(materialArtifactQuery.selection("material-1")).thenReturn(MaterialSelection.related());
        when(materialArtifactQuery.findLatest("material-1")).thenReturn(Optional.of(materialArtifact));
        CaseMaterialFactSet.EvidenceRef materialRef = new CaseMaterialFactSet.EvidenceRef(
                "material-1", "采购合同.pdf", 1, 1, "material-fact-1", sync.getSummary(), "1.0");
        CaseMaterialFactSet.CaseMaterialFact materialFact = new CaseMaterialFactSet.CaseMaterialFact(
                "case-fact-1", "CONTRACT_RELATION", "contract", Map.of("text", sync.getSummary()),
                List.of(materialRef));
        when(materialFactQuery.findLatestCaseFactSet(sessionId)).thenReturn(new CaseMaterialFactSet(
                "set-1", sessionId, "1", "CASE_READY", List.of("合同关系"), List.of(), List.of(),
                List.of(materialFact), List.of()));
        MaterialArtifactEntry artifact = new MaterialArtifactEntry(
                "material-1", "1", "1", true, "RELATED", false,
                sync.getSummary(),
                List.of(new MaterialArtifactEntry.PageQuality(1, "READABLE", 0.99, false)),
                "采购合同.pdf");
        StandaloneInputPack pack = new StandaloneInputPack(
                sessionId, "3", Instant.parse("2026-09-09T00:00:00Z"),
                sync.getSummary(), sync.getAnalysisFocus(), sync.getOurRole(), sync.getGoal(),
                "READY", List.of(artifact), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), "", "");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId(sessionId).inputRevision(3L).factRevision(0L).issueRevision(0L)
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .executionStatus(CaseAnalysisRepairJobService.EXEC_IDLE)
                .rowVersion(0).sync(sync).standaloneInputPack(pack)
                .attachmentIds(List.of("material-1")).build();
        repository.update(doc);

        mvc.perform(post("/legal-ai/cases/next-step")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "sessionId", sessionId,
                                "expectedRevision", 3,
                                "actionId", "production-p03",
                                "action", "STEP1_NEXT"))))
                .andExpect(status().isOk());

        CaseAnalysisSessionDocument stored = repository.findById(sessionId).orElseThrow();
        assertNotNull(stored.getOrganize());
        org.junit.jupiter.api.Assertions.assertFalse(stored.getOrganize().getPropositions().isEmpty());
        org.junit.jupiter.api.Assertions.assertFalse(stored.getOrganize().getElements().isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(stored.getOrganize().getPropositions().stream()
                .allMatch(row -> row.getSessionId().equals(sessionId)));
    }

    @Test
    void exposesRevisionP02P03P05AndStaleGatesOverRealHttpGraph() throws Exception {
        String conflict = repository.create();
        CaseAnalysisSessionDocument conflictDoc = step3Ready(conflict, 7);
        repository.update(conflictDoc);
        postNext(conflict, 6, "conflict", "STEP3_NEXT")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("REVISION_CONFLICT"));

        String p02 = repository.create();
        repository.update(CaseAnalysisSessionDocument.builder()
                .sessionId(p02).inputRevision(0L).factRevision(0L).issueRevision(0L)
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .executionStatus(CaseAnalysisRepairJobService.EXEC_IDLE).rowVersion(0).build());
        postNext(p02, 0, "p02", "STEP1_NEXT")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("P02_NOT_READY"));

        String p03 = repository.create();
        repository.update(CaseAnalysisSessionDocument.builder()
                .sessionId(p03).inputRevision(0L).factRevision(0L).issueRevision(0L)
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .executionStatus(CaseAnalysisRepairJobService.EXEC_IDLE).rowVersion(0).build());
        postNext(p03, 0, "p03", "STEP2_NEXT")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("P03_NOT_READY"));

        String p05 = repository.create();
        CaseAnalysisSessionDocument p05Doc = step3Ready(p05, 5);
        p05Doc.setAnalysisIssues(List.of());
        p05Doc.setIssueConclusions(List.of());
        p05Doc.setDisputes(List.of());
        repository.update(p05Doc);
        postNext(p05, 5, "p05", "STEP3_NEXT")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("P05_NOT_READY"));

        String stale = repository.create();
        CaseAnalysisSessionDocument staleDoc = step3Ready(stale, 7);
        staleDoc.getOrganize().getElements().get(0).setRevision("6");
        repository.update(staleDoc);
        postNext(stale, 7, "stale", "STEP3_NEXT")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("STALE_RESULT"));
    }

    private org.springframework.test.web.servlet.ResultActions postNext(
            String sessionId, long revision, String actionId, String action) throws Exception {
        return mvc.perform(post("/legal-ai/cases/next-step")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of(
                        "sessionId", sessionId,
                        "expectedRevision", revision,
                        "actionId", actionId,
                        "action", action))));
    }

    private static CaseAnalysisSessionDocument step3Ready(String sessionId, long revision) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId("fact-1");
        fact.setSemanticType("CONTRACT_RELATION");
        fact.setProposition("双方签订买卖合同");
        fact.setStatus("PROVEN");
        fact.setFactRevision(String.valueOf(revision));

        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId("prop-1");
        proposition.setStatus(SupportStatus.SUPPORTED);
        proposition.setSupportingFactIds(List.of(fact.getCaseFactId()));
        SourceRef sourceRef = new SourceRef(
                "material-1", "合同.pdf", 1, 1, fact.getCaseFactId(), "双方签订买卖合同",
                "1.0", SourceRefType.MATERIAL_SEGMENT, "fact-1");
        fact.setSourceRefs(List.of(sourceRef));
        proposition.setSourceRefs(List.of(sourceRef));
        proposition.setSessionId(sessionId);
        proposition.setRevision(String.valueOf(revision));

        AnalysisElement element = new AnalysisElement();
        element.setElementId("element-1");
        element.setDomain("CONTRACT");
        element.setScenarioCode("CORE");
        element.setElementCode("CONTRACT_RELATION");
        element.setName("主体与合同关系");
        element.setSupportStatus(SupportStatus.SUPPORTED);
        element.setPropositionIds(List.of(proposition.getPropositionId()));
        element.setSupportingFactIds(List.of(fact.getCaseFactId()));
        element.setSourceRefs(List.of(sourceRef));
        element.setSessionId(sessionId);
        element.setRevision(String.valueOf(revision));

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setScenarioType("CONTRACT");
        organize.setScenarioTypes(List.of("SALE"));
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setCauseCode("SALE_CONTRACT");
        organize.setCanRunDownstream(true);
        organize.setLedgerFactRevision(String.valueOf(revision));
        organize.setCaseFacts(List.of(fact));
        organize.setPropositions(List.of(proposition));
        organize.setElements(List.of(element));

        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId("issue-1");
        issue.setTitle("合同关系是否成立");
        issue.setElementIds(List.of(element.getElementId()));
        issue.setElementCodes(List.of(element.getElementCode()));
        issue.setSessionId(sessionId);
        issue.setRevision(String.valueOf(revision));

        IssueConclusion conclusion = new IssueConclusion();
        conclusion.setConclusionId("conclusion-1");
        conclusion.setIssueId(issue.getIssueId());
        conclusion.setSupportingElementIds(List.of(element.getElementId()));
        conclusion.setConclusionType(IssueConclusion.ConclusionType.SUPPORTIVE);
        conclusion.setSessionId(sessionId);
        conclusion.setRevision(String.valueOf(revision));

        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setId("display-1");
        dispute.setTitle(issue.getTitle());
        dispute.setCanonicalIssueId(issue.getIssueId());

        EvidenceRef ref = new EvidenceRef();
        ref.setEvidenceId(fact.getCaseFactId());
        ref.setFactId(fact.getCaseFactId());
        ref.setType("FACT");
        ref.setOrigin("P03");
        ref.setStatus("VERIFIED");
        ref.setUsableFor(List.of("P06", "P07", "P08", "P09", "P10"));
        EvidenceSnapshot evidence = new EvidenceSnapshot();
        evidence.setSnapshotId("http-evidence");
        evidence.setSessionId(sessionId);
        evidence.setSourceRevision(String.valueOf(revision));
        evidence.setHash("http-fixed");
        evidence.setEvidence(new ArrayList<>(List.of(ref)));

        return CaseAnalysisSessionDocument.builder()
                .sessionId(sessionId)
                .inputRevision(revision)
                .factRevision(revision)
                .issueRevision(revision)
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .executionStatus(CaseAnalysisRepairJobService.EXEC_IDLE)
                .rowVersion(0)
                .organize(organize)
                .analysisIssues(List.of(issue))
                .issueConclusions(List.of(conclusion))
                .disputes(List.of(dispute))
                .evidenceSnapshot(evidence)
                .nodeRuns(List.of(
                        NodeRunRecord.builder().runId("p03-run").promptNode("P03")
                                .status("SUCCEEDED").qualityStatus("PASSED").build(),
                        NodeRunRecord.builder().runId("p05-run").promptNode("P05")
                                .status("SUCCEEDED").qualityStatus("PASSED").build()))
                .build();
    }

}
