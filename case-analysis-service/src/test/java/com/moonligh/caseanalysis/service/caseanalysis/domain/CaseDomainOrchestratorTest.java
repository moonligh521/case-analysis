package com.moonligh.caseanalysis.service.caseanalysis.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePack;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseDomainOrchestratorTest {
    private final CaseDomainOrchestrator orchestrator = new CaseDomainOrchestrator(
            List.of(new ContractDomainProfile(), new TortDomainProfile()));

    @Test
    void routesContractToSingleProfile() {
        CaseOrganizeSnapshot s = snapshot("买卖合同纠纷");
        orchestrator.enrich(s);
        assertEquals("CONTRACT", s.getScenarioType());
        assertEquals(List.of("CONTRACT", "SALE"), s.getScenarioTypes());
        assertFalse(s.getScenarioConfirmationRequired());
        assertTrue(orchestrator.retrievalFocus(s).contains("付款"));
    }

    @Test
    void routesMixedCaseForHumanConfirmation() {
        CaseOrganizeSnapshot s = snapshot("合同纠纷及产品责任纠纷");
        orchestrator.enrich(s);
        assertEquals("MIXED", s.getScenarioType());
        assertTrue(s.getScenarioConfirmationRequired());
        assertEquals(2, s.getScenarioTypes().size());
    }

    @Test
    void leavesUnknownScenarioForManualConfirmation() {
        CaseOrganizeSnapshot s = snapshot("其他纠纷");
        orchestrator.enrich(s);
        assertEquals("UNRESOLVED", s.getScenarioType());
        assertTrue(s.getScenarioConfirmationRequired());
        assertTrue(s.getPendingChecks() == null || s.getPendingChecks().isEmpty());
        assertTrue(s.getScenarioRouteReason() != null && s.getScenarioRouteReason().contains("场景"));
    }

    @Test
    void constructionWorkAndContractingDoNotPretendToBeService() {
        for (String cause : List.of("建设工程施工合同纠纷", "承揽合同纠纷", "房屋租赁合同纠纷")) {
            CaseOrganizeSnapshot snapshot = snapshot(cause);
            orchestrator.enrich(snapshot);
            assertTrue(snapshot.getScenarioTypes().contains("CONTRACT"), cause);
            assertFalse(snapshot.getScenarioTypes().contains("SERVICE"), cause);
        }
    }

    @Test
    void productAndNetworkTortsStayOnTortCore() {
        for (String cause : List.of("产品责任纠纷", "网络侵权责任纠纷")) {
            CaseOrganizeSnapshot snapshot = snapshot(cause);
            orchestrator.enrich(snapshot);
            assertEquals(List.of("TORT"), snapshot.getScenarioTypes(), cause);
        }
    }

    @Test
    void contractCausesNeverLoadPremisesEnhancement() {
        DomainRulePackRegistry registry = DomainRulePackRegistry.loadDefaults();
        CaseOrganizeSnapshot property = snapshot("物业服务合同纠纷");
        orchestrator.enrich(property);
        assertEquals(
                List.of("CONTRACT_CORE", "SERVICE"),
                registry.resolve(property.getScenarioType(), property.getScenarioTypes()).stream()
                        .map(DomainRulePack::code).toList());

        CaseOrganizeSnapshot mallSale = snapshot("商场买卖合同纠纷");
        orchestrator.enrich(mallSale);
        assertEquals(
                List.of("CONTRACT_CORE", "SALE"),
                registry.resolve(mallSale.getScenarioType(), mallSale.getScenarioTypes()).stream()
                        .map(DomainRulePack::code).toList());
    }

    private static CaseOrganizeSnapshot snapshot(String cause) {
        CaseOrganizeSnapshot s = new CaseOrganizeSnapshot();
        s.setCauseOfAction(cause);
        s.setFacts(List.of("已发生争议，相关事实待核。"));
        return s;
    }
}
