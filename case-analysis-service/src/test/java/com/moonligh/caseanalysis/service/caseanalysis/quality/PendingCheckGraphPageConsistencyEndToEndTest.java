package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ContractScenarioCapability;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.FactCompletenessProfiler;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.FactConflictResolver;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 验收：场景能力包与冲突解析产生待核项后，案情梳理与知识图谱的 checkId 集合必须完全一致。
 */
class PendingCheckGraphPageConsistencyEndToEndTest {

    private final P03EvidenceLedgerCompiler ledgerCompiler = new P03EvidenceLedgerCompiler(
            new ObjectMapper(),
            new ContractScenarioRouter(),
            List.of(
                    new AcceptanceEvidenceExtractor(),
                    new WarrantyEvidenceExtractor(),
                    new GenericContractEvidenceExtractor()));

    private final P03SnapshotComposer snapshotComposer = new P03SnapshotComposer(new ObjectMapper());
    private final CaseKnowledgeProjector knowledgeProjector =
            new CaseKnowledgeProjector(new FactCompletenessProfiler(), new FactConflictResolver());
    private final ScenarioCapabilityRegistry scenarioRegistry =
            new ScenarioCapabilityRegistry(List.of(new ContractScenarioCapability()));
    private final CaseAnalysisPendingCheckService pendingCheckService = new CaseAnalysisPendingCheckService();

    @Test
    void organizeAndGraphShareSameCheckIdsAfterScenarioEnrichAndConflictResolve() throws Exception {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);

        CaseOrganizeSnapshot snap = buildSnapshotThroughGuards(sync, ledger);
        CaseKnowledgeGraph graph = knowledgeProjector.project("case-pending-e2e", sync, snap);

        injectSameKeyMaterialConflict(graph);
        new FactConflictResolver().resolve(graph);
        scenarioRegistry.enrich(graph);
        pendingCheckService.reconcile(snap, graph);

        Set<String> organizeIds = new HashSet<>(PendingCheckMerger.checkIds(snap.getPendingCheckItems()));
        Set<String> graphIds = new HashSet<>(PendingCheckMerger.checkIds(graph.getPendingCheckItems()));

        assertEquals(organizeIds, graphIds, "organize vs graph checkId mismatch");
        assertTrue(organizeIds.stream().anyMatch(id -> id.startsWith(PendingCheckIds.SCENARIO_PREFIX)),
                "expected scenario capability pending checks");
        assertTrue(organizeIds.stream().anyMatch(id -> id.startsWith(PendingCheckIds.CONFLICT_PREFIX)),
                "expected conflict pending checks");
        assertTrue(organizeIds.stream().anyMatch(id -> id.startsWith("CONTRACT:")),
                "expected ledger deterministic pending checks");
        assertEquals(organizeIds.size(), snap.getPendingChecks().size(),
                "legacy projection must not drop checkIds");
        long pendingCount = snap.getPendingCheckItems().stream()
                .filter(p -> p != null && (p.getStatus() == null || "PENDING".equals(p.getStatus())))
                .count();
        assertTrue(pendingCount <= 10, "graph/page pending must stay <= 10 after reconcile, got " + pendingCount);
    }

    @Test
    void projectorKeepsPendingWithinLimitAfterCompletenessMerge() throws Exception {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);
        CaseOrganizeSnapshot snap = buildSnapshotThroughGuards(sync, ledger);

        // 人为塞入超额完整度候选项，验证投影后仍被限流
        for (int i = 0; i < 8; i++) {
            snap.getPendingCheckItems().add(PendingCheckFactory.completenessHint(
                    "EXTRA_" + i, "补充泛化材料" + i));
        }
        CaseKnowledgeGraph graph = knowledgeProjector.project("case-limit-e2e", sync, snap);
        scenarioRegistry.enrich(graph);
        pendingCheckService.reconcile(snap, graph);

        assertTrue(snap.getPendingCheckItems().size() <= 10);
        assertTrue(graph.getPendingCheckItems().size() <= 10);
        assertEquals(
                PendingCheckMerger.checkIds(snap.getPendingCheckItems()),
                PendingCheckMerger.checkIds(graph.getPendingCheckItems()));
    }

    private CaseOrganizeSnapshot buildSnapshotThroughGuards(CaseSyncSnapshot sync, P03EvidenceLedger ledger) {
        CaseOrganizeSnapshot narrative = new CaseOrganizeSnapshot();
        narrative.setPlaintiffs(List.of("甲公司"));
        narrative.setDefendants(List.of("乙公司"));
        narrative.setCauseOfAction("买卖合同纠纷");
        narrative.setFacts(List.of(
                "[用户陈述] 2022年签订采购合同",
                "[材料:采购合同.pdf · p.3] 合同第3.3条约定项目方支付97%后支付37%货款"));
        narrative.setClaims(List.of("请求支付货款"));
        // 场景违约缺口需明确违约争点，不能仅靠欠款触发（见 P03 本轮设计）
        if (sync.getSummary() != null && !sync.getSummary().contains("违约金")) {
            sync.setSummary(sync.getSummary() + " 另主张逾期付款违约金。");
        }

        CaseOrganizeSnapshot snap = snapshotComposer.compose(sync, ledger, narrative);
        snap.setOrganizeMode("NORMAL");
        OrganizeFactSeedGuard.apply(snap);
        OrganizeOutputGuard.apply(snap);
        PendingCheckInvariant.enforce(ledger, snap);
        PendingCheckMerger.normalizeSnapshot(snap);
        return snap;
    }

    /** 构造同合同金额字段、双锚点材料冲突，触发 FactConflictResolver。 */
    private static void injectSameKeyMaterialConflict(CaseKnowledgeGraph graph) {
        EvidenceFact a = new EvidenceFact();
        a.setId("conflict-a");
        a.setType("CONTRACT_PRICE");
        a.setValue("合同金额100万");
        a.setSourceType("MATERIAL");
        a.setSourceLocator("合同A.pdf p.1");
        a.setQuote("合同金额100万");
        a.setStatus(KnowledgeStatus.CONFIRMED);
        a.setConfidence(1D);

        EvidenceFact b = new EvidenceFact();
        b.setId("conflict-b");
        b.setType("CONTRACT_PRICE");
        b.setValue("合同金额120万");
        b.setSourceType("MATERIAL");
        b.setSourceLocator("合同B.pdf p.1");
        b.setQuote("合同金额120万");
        b.setStatus(KnowledgeStatus.CONFIRMED);
        b.setConfidence(1D);

        graph.getFacts().add(a);
        graph.getFacts().add(b);
    }
}
