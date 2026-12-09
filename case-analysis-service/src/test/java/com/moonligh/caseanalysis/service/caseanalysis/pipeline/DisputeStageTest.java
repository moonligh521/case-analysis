package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.Importance;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CanonicalIssueAnalysisService;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchExecutionPort;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchExecutionService;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.agent.DisputeFocusAgent;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisSchemaValidator;
import com.moonligh.caseanalysis.service.caseanalysis.normalize.OrganizeNormalizer;
import com.moonligh.caseanalysis.service.caseanalysis.project.CaseAnalysisStageProjector;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeCoverageGuard;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.tool.LegalRetrievalTools;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DisputeStageTest {

    @Mock
    private DisputeFocusAgent disputeFocusAgent;

    @Mock
    private LegalRetrievalTools legalRetrievalTools;

    @Mock
    private CaseAnalysisSupport support;

    @Mock
    private CaseAnalysisSessionRepository repository;

    @Mock
    private CaseAnalysisPromptCatalog promptCatalog;

    @Spy
    private com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties pkuLawProperties =
            new com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties();

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @Spy
    private CaseAnalysisLlmJsonGate jsonGate =
            new CaseAnalysisLlmJsonGate(new ObjectMapper(), new CaseAnalysisSchemaValidator(new ObjectMapper()));

    @Spy
    private DisputeCoverageGuard disputeCoverageGuard = new DisputeCoverageGuard();

    /** 真实整理器：P04 入参走编号要点，不 mock 投影链路。 */
    @Spy
    private OrganizeNormalizer organizeNormalizer = new OrganizeNormalizer();

    /** 真实投影器：断言 LLM 载荷是视图 JSON 而非 organize dump。 */
    @Spy
    private CaseAnalysisStageProjector stageProjector = new CaseAnalysisStageProjector();

    @Mock
    private ScenarioCapabilityRegistry scenarioCapabilityRegistry;

    @InjectMocks
    private DisputeStage disputeStage;

    @BeforeEach
    void stubOverlays() {
        org.mockito.Mockito.lenient()
                .when(scenarioCapabilityRegistry.overlays(any(), anyString())).thenReturn(List.of());
    }

    @Test
    void runsP04ThenRetrievalThenP05() throws Exception {
        DocumentPanelItem verifiedLaw = DocumentPanelItem.statute(
                "民法典", "600",
                "出卖人应当按照约定或者交易习惯向买受人交付提取标的物单证以外的有关单证和资料，"
                        + "买受人应按约履行相应义务。", null);
        verifiedLaw.setRetrievalHitId("law-600");
        verifiedLaw.setTimeliness("现行有效");
        ResearchExecutionPort researchPort = new ResearchExecutionPort() {
            @Override
            public SearchResult searchNormative(
                    CaseAnalysisSessionDocument doc,
                    com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion question) {
                return SearchResult.success(List.of(verifiedLaw));
            }

            @Override
            public SearchResult searchCases(
                    CaseAnalysisSessionDocument doc,
                    com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion question) {
                return SearchResult.success(List.of());
            }
        };
        AuthorityRefVerifier verifier = new AuthorityRefVerifier();
        CanonicalIssueAnalysisService canonicalService = new CanonicalIssueAnalysisService(
                new IssueCandidateLibrary(),
                new ResearchQuestionFactory(),
                verifier,
                new IssueConclusionCompiler(),
                new ResearchExecutionService(researchPort, verifier));
        org.springframework.test.util.ReflectionTestUtils.setField(
                disputeStage, "canonicalIssueAnalysisService", canonicalService);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("民间借贷纠纷");
        organize.setCauseCode("9000");
        organize.setFacts(List.of("原告出借10万"));
        organize.setLedgerFactRevision("0");
        AnalysisElement canonicalElement = new AnalysisElement();
        canonicalElement.setElementId("element-loan-formation");
        canonicalElement.setDomain("CONTRACT");
        canonicalElement.setElementCode("FORMATION");
        canonicalElement.setName("借款合同成立");
        canonicalElement.setImportance(Importance.CRITICAL);
        canonicalElement.setSupportStatus(SupportStatus.UNKNOWN);
        organize.setElements(List.of(canonicalElement));

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(organize);

        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);

        when(disputeFocusAgent.generateFocus(anyString(), eq("9000"), eq("民间借贷纠纷"), any()))
                .thenReturn(
                        """
                        {"disputes":[
                          {"id":"d1","title":"借款合同是否成立","factBasis":"转账记录","retrievalQuery":"民间借贷 成立","elaboration":"偷偷写了长文"},
                          {"id":"d2","title":"逾期清偿责任范围","factBasis":"催收记录","retrievalQuery":"民间借贷 清偿","elaboration":""},
                          {"id":"d3","title":"利息约定是否有效","factBasis":"借条利率","retrievalQuery":"民间借贷 利息","elaboration":""}
                        ]}
                        """);
        when(disputeFocusAgent.elaborateFocus(anyString(), eq("9000"), eq("民间借贷纠纷"), any()))
                .thenAnswer(inv -> {
                    String payload = inv.getArgument(0);
                    com.fasterxml.jackson.databind.JsonNode disputes =
                            objectMapper.readTree(payload).path("disputes");
                    assertEquals(1, disputes.size(), "P05 必须按争点切片，一次只阐述一条");
                    String id = disputes.get(0).path("id").asText();
                    return switch (id) {
                        case "d1" -> """
                                {"disputes":[{"id":"d1","title":"借款合同是否成立","elaboration":"结合检索命中，借款关系成立。","retrievalQuery":"民间借贷 成立"}]}
                                """;
                        case "d2" -> """
                                {"disputes":[{"id":"d2","title":"逾期清偿责任范围","elaboration":"应偿还本金及利息。","retrievalQuery":"民间借贷 清偿"}]}
                                """;
                        default -> """
                                {"disputes":[{"id":"d3","title":"利息约定是否有效","elaboration":"利率未超限。","retrievalQuery":"民间借贷 利息"}]}
                                """;
                    };
                });

        disputeStage.run(ctx);

        /** 捕获 P04 入参，确认不再整包 dump 梳理 JSON。 */
        ArgumentCaptor<String> p04Captor = ArgumentCaptor.forClass(String.class);
        verify(disputeFocusAgent).generateFocus(p04Captor.capture(), eq("9000"), eq("民间借贷纠纷"), any());
        String p04Payload = p04Captor.getValue();
        assertFalse(p04Payload.contains("已确认案情梳理 JSON"));
        assertTrue(p04Payload.contains("factBullets") || p04Payload.contains("F01"));
        ArgumentCaptor<String> p05Payload = ArgumentCaptor.forClass(String.class);
        verify(disputeFocusAgent, org.mockito.Mockito.times(3))
                .elaborateFocus(p05Payload.capture(), eq("9000"), eq("民间借贷纠纷"), any());
        /** P05 用投影检索命中，且不得带上 P04 偷写的阐述。 */
        List<String> p05Payloads = p05Payload.getAllValues();
        assertEquals(3, p05Payloads.size());
        for (String payload : p05Payloads) {
            assertTrue(payload.contains("retrievalHits"));
            assertFalse(payload.contains("偷偷写了长文"));
            com.fasterxml.jackson.databind.JsonNode disputes = objectMapper.readTree(payload).path("disputes");
            assertEquals(1, disputes.size());
        }
        assertTrue(p05Payloads.stream().anyMatch(p -> p.contains("民法典")));
        assertTrue(p05Payloads.stream().noneMatch(p -> p.contains("候选法规")));
        /** 用户可见梳理原文不得被阶段改写。 */
        assertEquals(List.of("原告出借10万"), doc.getOrganize().getFacts());

        assertTrue(doc.getDisputes().size() >= 3);
        CaseDisputeItem item = doc.getDisputes().stream()
                .filter(d -> "d1".equals(d.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("借款合同是否成立", item.getTitle());
        assertEquals("结合检索命中，借款关系成立。", item.getElaboration());
        assertEquals("民间借贷 成立", item.getRetrievalQuery());
        assertEquals("READY", item.getDescriptionStatus());
        doc.getDisputes().forEach(d -> assertEquals("READY", d.getDescriptionStatus()));
        assertEquals(CaseAnalysisStepEnum.DISPUTE.getCode(), doc.getStep());
        assertEquals(CaseAnalysisStatusEnum.READY.getCode(), doc.getStatus());
        verify(repository).update(doc);
        verify(support).clearDownstream(eq(doc), eq(CaseAnalysisStepEnum.DISPUTE));
        assertEquals("d1", item.getId(), "display id must remain stable");
        assertNotNull(item.getCanonicalIssueId());
        assertNotNull(item.getConclusionType());
        assertEquals("结合检索命中，借款关系成立。", item.getElaboration());
        assertTrue(doc.getDisputes().stream().allMatch(row ->
                row.getCanonicalIssueId() != null
                        && doc.getAnalysisIssues().stream().anyMatch(issue ->
                                issue.getIssueId().equals(row.getCanonicalIssueId())
                                        && (issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.ACTIVE
                                                || issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.USER_ADDED)
                                        && issue.getRevision().equals(String.valueOf(doc.getIssueRevision())))
                        && doc.getIssueConclusions().stream().anyMatch(conclusion ->
                                conclusion.getIssueId().equals(row.getCanonicalIssueId())
                                        && conclusion.getRevision().equals(String.valueOf(doc.getIssueRevision())))));
        assertTrue(doc.getDisputes().stream()
                .filter(row -> !"d1".equals(row.getId()))
                .allMatch(row -> doc.getAnalysisIssues().stream().anyMatch(issue ->
                        issue.getIssueId().equals(row.getCanonicalIssueId())
                                && issue.getStatus()
                                        == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.USER_ADDED)));

        assertNotNull(doc.getNodeRuns());
        NodeRunRecord p04 = doc.getNodeRuns().stream()
                .filter(r -> "P04".equals(r.getPromptNode()))
                .findFirst()
                .orElseThrow();
        NodeRunRecord p05 = doc.getNodeRuns().stream()
                .filter(r -> "P05".equals(r.getPromptNode()) && r.getTargetRef() == null)
                .findFirst()
                .orElseThrow();
        assertEquals("SUCCEEDED", p04.getStatus());
        assertEquals("SUCCEEDED", p05.getStatus());
        assertEquals("DISPUTE", p04.getStep());
        assertEquals("DISPUTE", p05.getStep());
    }

    @Test
    void guardP04ClearsSneakyElaborationWhenP05FallsBack() {
        /** P05 空结果回落到 P04 候选，用于证明 Guard 已清空偷写阐述。 */
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("民间借贷纠纷");
        organize.setCauseCode("9000");
        organize.setFacts(List.of("原告出借10万"));

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(organize);
        doc.setRuntimeVersion(java.util.Map.of("legacyCanonicalCompatibility", true));

        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);

        /** P04 故意带上阐述，检索前必须被 Guard 清掉；给出 ≥3 条避免质量门禁重试/补条干扰。 */
        when(disputeFocusAgent.generateFocus(anyString(), eq("9000"), eq("民间借贷纠纷"), any()))
                .thenReturn(
                        """
                        {"disputes":[
                          {"id":"d1","title":"借款合同是否成立","factBasis":"转账","retrievalQuery":"民间借贷","elaboration":"偷偷写了长文"},
                          {"id":"d2","title":"逾期清偿责任范围","factBasis":"催收","retrievalQuery":"清偿责任","elaboration":""},
                          {"id":"d3","title":"利息约定是否有效","factBasis":"利率","retrievalQuery":"利息约定","elaboration":""}
                        ]}
                        """);
        when(legalRetrievalTools.dedupeKey(any(), any())).thenAnswer(inv -> {
            CaseDisputeItem d = inv.getArgument(1);
            return d.getRetrievalQuery() != null ? d.getRetrievalQuery() : d.getTitle();
        });
        when(legalRetrievalTools.retrieve(any(), any(), eq("both")))
                .thenReturn(new LegalRetrievalTools.RetrievalHits(null, "q", "cq", List.of(), List.of()));
        /** 空 disputes 触发回落；允许质量重试再调一次 elaborateFocus。 */
        when(disputeFocusAgent.elaborateFocus(anyString(), eq("9000"), eq("民间借贷纠纷"), any()))
                .thenReturn("{\"disputes\":[]}");

        disputeStage.run(ctx);

        CaseDisputeItem d1 = doc.getDisputes().stream()
                .filter(d -> "d1".equals(d.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("", d1.getElaboration());
        assertTrue(doc.getDisputes().size() >= 3);
        verify(disputeFocusAgent, org.mockito.Mockito.atLeastOnce())
                .elaborateFocus(anyString(), eq("9000"), eq("民间借贷纠纷"), any());
    }

    @Test
    void missingCanonicalLedgerFailsClosedUnlessExplicitLegacyMarkerExists() {
        CaseAnalysisSessionDocument current = new CaseAnalysisSessionDocument();
        java.lang.reflect.InvocationTargetException failure = assertThrows(
                java.lang.reflect.InvocationTargetException.class,
                () -> {
                    java.lang.reflect.Method method = DisputeStage.class.getDeclaredMethod(
                            "prepareCanonicalP04", CaseAnalysisSessionDocument.class, List.class);
                    method.setAccessible(true);
                    method.invoke(disputeStage, current, List.of());
                });
        assertTrue(failure.getCause() instanceof IllegalStateException);
        assertTrue(failure.getCause().getMessage().contains("P03_NOT_READY"));

        current.setRuntimeVersion(java.util.Map.of("legacyCanonicalCompatibility", true));
        Boolean legacy = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                disputeStage, "prepareCanonicalP04", current, List.of());
        assertEquals(Boolean.FALSE, legacy);
        assertTrue(current.getCanonicalWarnings().contains("LEGACY_CANONICAL_COMPATIBILITY"));
    }
}
