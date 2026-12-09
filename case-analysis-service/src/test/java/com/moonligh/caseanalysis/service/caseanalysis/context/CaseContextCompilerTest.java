package com.moonligh.caseanalysis.service.caseanalysis.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseContextCompilerTest {

    private static final String UNIQUE_STATUTE_BODY = "UNIQUE_STATUTE_BODY_" + "法".repeat(700);
    private static final String UNIQUE_CASE_OPINION = "UNIQUE_CASE_OPINION_" + "判".repeat(700);

    @Test
    void p04UsesMinimalProjectionAndProducesBudgetManifest() {
        DisputeInputView view = new DisputeInputView();
        view.setCauseName("买卖合同纠纷");
        view.setCauseCode("CIV.3.0088");
        view.setParties(Map.of("plaintiffs", List.of("甲公司"), "defendants", List.of("乙公司"), "thirdParties", List.of()));
        view.setFactBullets(new ArrayList<>(List.of(
                "F01 [文件] 合同3.1约定签约后支付30%。",
                "F02 [文件] 合同3.2约定初验后支付30%。")));
        view.setClaimBullets(List.of("C01 支付欠付合同款"));
        view.setConflicts(List.of());
        view.setRules(Map.of("maxDisputes", 5));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("case-1");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phaseA = new ContractPaymentPhase();
        phaseA.setPhase("3.1");
        phaseA.setRatio("30%");
        phaseA.setAmount("300000");
        phaseA.setConditions("签约后支付");
        phaseA.setSource("合同.pdf:p.3");
        phaseA.setConditionStatus("UNPROVEN");
        ContractPaymentPhase phaseB = new ContractPaymentPhase();
        phaseB.setPhase("3.2");
        phaseB.setRatio("30%");
        phaseB.setAmount("300000");
        phaseB.setConditions("初验后支付");
        phaseB.setSource("合同.pdf:p.3");
        phaseB.setConditionStatus("UNPROVEN");
        organize.setPaymentPhases(List.of(phaseA, phaseB));
        doc.setOrganize(organize);

        CompiledNodeContext compiled = new CaseContextCompiler(new ObjectMapper()).compileP04(doc, view);

        String json = compiled.getPayloadJson();
        assertTrue(compiled.getPayloadJson().contains("factBullets"));
        assertTrue(json.indexOf("paymentLedgerSummary") < json.indexOf("factBullets")
                || json.contains("claimLedgerSummary"));
        assertTrue(json.contains("\"conditionStatus\"") || json.contains("conditionCodes"));
        assertFalse(json.contains("ENTERPRISE_FACT_PACK"));
        // P04 入模为付款骨架，不塞条款原文；原文留 organize 账本。
        assertFalse(json.contains("\"conditions\":\"签约后支付\""));
        assertTrue(((Number) compiled.getManifest().get("inputChars")).intValue() < 9500);
        assertTrue(((Number) compiled.getManifest().get("modelInputLimit")).intValue() == 14000);
    }

    @Test
    void compileResultUsesIssueConclusionProjectionWithoutDumpingHitBodies() {
        CaseAnalysisContext ctx = fiveDisputeResultContext();

        CompiledNodeContext compiled = new CaseContextCompiler(new ObjectMapper()).compileResult("P06", ctx);

        String json = compiled.getPayloadJson();
        int chars = ((Number) compiled.getManifest().get("inputChars")).intValue();
        assertTrue(chars <= 5_000, "P06 chars=" + chars);
        assertTrue(json.contains("P06-ISSUE-CONCLUSION-PROJECTION-V1"));
        assertTrue(json.contains("\"issueConclusions\""));
        assertFalse(json.contains("DocumentPanelItem"));
        assertFalse(json.contains(UNIQUE_STATUTE_BODY));
        assertFalse(json.contains(UNIQUE_CASE_OPINION));
    }

    @Test
    void everyResultTabUsesIndependentPayloadWithinHardBudget() {
        CaseAnalysisContext ctx = fiveDisputeResultContext();
        CaseContextCompiler compiler = new CaseContextCompiler(new ObjectMapper());

        for (String node : List.of("P06", "P07", "P08", "P09", "P10")) {
            CompiledNodeContext compiled = compiler.compileResult(node, ctx);
            int chars = ((Number) compiled.getManifest().get("inputChars")).intValue();
            assertTrue(chars <= 5_000, node + " chars=" + chars);
            if ("P09".equals(node)) {
                assertFalse(compiled.getPayloadJson().contains("\\\"retrieval\\\""));
                assertFalse(compiled.getPayloadJson().contains("\\\"keyFacts\\\""));
            }
            if ("P08".equals(node)) {
                assertFalse(compiled.getPayloadJson().contains("claimLedgerSummary"));
            }
            if ("P10".equals(node)) {
                assertFalse(compiled.getPayloadJson().contains("\\\"attachmentLedger\\\""));
            }
        }
    }

    @Test
    void compileP11AuditsTitlesNotFilledResultBodies() {
        CaseAnalysisContext ctx = fiveDisputeResultContext();
        CaseAnalysisResults results = filledResults();

        CompiledNodeContext compiled = new CaseContextCompiler(new ObjectMapper()).compileP11(ctx, results);

        String json = compiled.getPayloadJson();
        int chars = ((Number) compiled.getManifest().get("inputChars")).intValue();
        assertTrue(chars < 9500, "P11 chars=" + chars);
        assertTrue(json.contains("P11-AUDIT-CONTEXT-V1"));
        assertTrue(json.contains("第六百二十六条") || json.contains("statuteCount"));
        assertFalse(json.contains("UNIQUE_STATUTE_BODY_"));
        assertFalse(json.contains("UNIQUE_CASE_OPINION_"));
    }

    @Test
    void compileP11IncludesStructuredPaymentPlanFromOrganize() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        List<ContractPaymentPhase> phases = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            ContractPaymentPhase phase = new ContractPaymentPhase();
            phase.setPhase("3." + i);
            phase.setRatio(i == 4 ? "3%" : "30%");
            phase.setAmount("¥" + i);
            phase.setConditions("第" + i + "期条件");
            phase.setSource("采购合同.pdf:p.3--4");
            phase.setStatus("CONFIRMED");
            phase.setConditionStatus("UNPROVEN");
            phase.setClaimStatus("NOT_CONFIRMED");
            phase.setDispute("第" + i + "期成就待核");
            phase.setEvidenceFactIds(List.of("fact-3" + i));
            phase.setEvidencePages(List.of("采购合同.pdf:p.3"));
            phases.add(phase);
        }
        organize.setPaymentPhases(phases);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("p11-payment");
        doc.setOrganize(organize);
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);

        CompiledNodeContext compiled = new CaseContextCompiler(new ObjectMapper()).compileP11(ctx, new CaseAnalysisResults());

        String json = compiled.getPayloadJson();
        assertEquals(4, ((Number) compiled.getManifest().get("paymentPhaseCount")).intValue());
        assertTrue(json.contains("\"phase\":\"3.1\""));
        assertTrue(json.contains("\"phase\":\"3.4\""));
        assertTrue(json.contains("\"status\":\"CONFIRMED\""));
        assertTrue(json.contains("paymentPlanRule"));
        assertTrue(json.contains("不得以") || json.contains("付款计划"));
    }

    @Test
    void resultTabsNeverReceivePaymentClauseOrPlanFromOrganize() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        List<ContractPaymentPhase> phases = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            ContractPaymentPhase phase = new ContractPaymentPhase();
            phase.setPhase("3." + i);
            phase.setRatio(i == 4 ? "10%" : "30%");
            phase.setConditions("第" + i + "期付款条件：验收、开票及付款申请资料齐备后支付。");
            phase.setSource("超大采购合同.pdf");
            phase.setStatus("CONFIRMED");
            phase.setConditionStatus("UNPROVEN");
            phase.setClaimStatus("NOT_CONFIRMED");
            phase.setDispute("第" + i + "期条件是否成就待核验");
            phase.setEvidenceFactIds(List.of("fact-3" + i));
            phase.setEvidencePages(List.of("采购合同.pdf:p.3"));
            phases.add(phase);
        }
        organize.setPaymentPhases(phases);
        CaseAnalysisSessionDocument doc =
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        doc.getOrganize().setPaymentPhases(phases);

        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        CaseContextCompiler compiler = new CaseContextCompiler(new ObjectMapper());
        for (String node : List.of("P06", "P07", "P08", "P09", "P10")) {
            CompiledNodeContext compiled = compiler.compileResult(node, ctx);
            String json = compiled.getPayloadJson();
            assertEquals(0, ((Number) compiled.getManifest().get("paymentPhaseCount")).intValue());
            assertFalse(json.contains("\"phase\":\"3.4\""), node);
            assertFalse(json.contains("\"conditions\":\"第4期付款条件"), node);
        }
    }

    private static CaseAnalysisContext fiveDisputeResultContext() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setCauseCode("CIV.3.0088");
        organize.setPlaintiffs(List.of("甲公司"));
        organize.setDefendants(List.of("乙公司"));
        organize.setClaims(List.of("支付欠付合同款及违约金", "确认合同有效"));
        List<String> facts = new ArrayList<>();
        for (int i = 1; i <= 17; i++) {
            facts.add("F" + String.format("%02d", i) + " [文件] 采购合同.pdf p." + i
                    + " 约定签约后支付30%、初验后支付30%、终验后支付40%。"
                    + "甲方已付第一期，第二期验收单与发票是否齐备存在争议。".repeat(8));
        }
        organize.setFacts(facts);
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setRatio("30%");
        phase.setAmount("90万元");
        phase.setConditions("合同签订后7日内支付");
        phase.setDueRule("签约日起算");
        phase.setSource("采购合同.pdf");
        phase.setStatus("CONFIRMED");
        organize.setPaymentPhases(List.of(phase));

        List<CaseDisputeItem> disputes = new ArrayList<>();
        String[] titles = {
                "30%进度款是否已支付",
                "初验后30%是否到期",
                "终验条件是否成就",
                "逾期付款违约金是否支持",
                "项目方未付款能否对抗"
        };
        for (int i = 0; i < titles.length; i++) {
            CaseDisputeItem item = new CaseDisputeItem();
            item.setId("D" + (i + 1));
            item.setTitle(titles[i]);
            item.setFactBasis("依据合同第3." + (i + 1) + "条及验收单、发票、银行流水。"
                    + "双方对付款条件是否成就存在争议。".repeat(12));
            item.setRetrievalQuery(titles[i] + " 买卖合同纠纷 民法典");
            disputes.add(item);
        }

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("session-1");
        doc.setOrganize(organize);
        doc.setDisputes(disputes);
        var projectionFixture =
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        organize.setLedgerFactRevision(projectionFixture.getOrganize().getLedgerFactRevision());
        organize.setPropositions(projectionFixture.getOrganize().getPropositions());
        organize.setElements(projectionFixture.getOrganize().getElements());
        doc.setIssueRevision(projectionFixture.getIssueRevision());
        doc.setFactRevision(projectionFixture.getFactRevision());
        doc.setAnalysisIssues(projectionFixture.getAnalysisIssues());
        doc.setIssueConclusions(projectionFixture.getIssueConclusions());
        doc.setAuthorityRefs(projectionFixture.getAuthorityRefs());
        doc.setEvidenceSnapshot(projectionFixture.getEvidenceSnapshot());

        List<DocumentPanelItem> statutes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            DocumentPanelItem s = DocumentPanelItem.statute(
                    "中华人民共和国民法典",
                    "第六百二" + i + "条",
                    UNIQUE_STATUTE_BODY,
                    "对本案价款支付条件的适用解释。".repeat(20));
            statutes.add(s);
        }
        List<DocumentPanelItem> cases = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            DocumentPanelItem c = DocumentPanelItem.referenceCase(
                    "某买卖合同纠纷案" + i,
                    "(2023)京0" + i + "民终" + (100 + i) + "号",
                    "验收后应当支付到期价款。",
                    "与本案付款条件相近");
            c.setCourtOpinion(UNIQUE_CASE_OPINION);
            c.setJudgmentResult("支持价款请求，部分支持违约金。".repeat(10));
            cases.add(c);
        }

        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        ctx.setStatuteHits(statutes);
        ctx.setCaseHits(cases);
        return ctx;
    }

    private static CaseAnalysisResults filledResults() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        List<Map<String, Object>> statutes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", "中华人民共和国民法典");
            m.put("articleNo", "第六百二十六条");
            m.put("content", UNIQUE_STATUTE_BODY);
            statutes.add(m);
        }
        List<Map<String, Object>> similar = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", "某买卖合同纠纷案" + i);
            m.put("caseNo", "(2023)京0" + i + "民终" + (100 + i) + "号");
            m.put("opinion", UNIQUE_CASE_OPINION);
            m.put("summary", UNIQUE_CASE_OPINION);
            similar.add(m);
        }
        results.getLawApply().setStatutes(statutes);
        results.getLawApply().setCases(similar);
        results.getJudgment().setSimilarCases(similar);
        results.getJudgment().setNote("类案参考");
        results.getOpinion().setTitle("代理意见");
        results.getOpinion().setSections(List.of(Map.of(
                "heading", "一、事实与理由",
                "content", UNIQUE_STATUTE_BODY)));
        results.getEvidence().setExisting(List.of(Map.of("name", "采购合同.pdf", "note", UNIQUE_CASE_OPINION)));
        results.getExtend().setItems(List.of(Map.of("question", "时效", "answer", UNIQUE_STATUTE_BODY)));
        return results;
    }
}
