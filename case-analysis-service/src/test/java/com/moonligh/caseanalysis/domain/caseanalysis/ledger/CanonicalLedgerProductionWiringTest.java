package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.service.caseanalysis.pipeline.OrganizeStage;
import java.lang.reflect.Modifier;
import org.junit.jupiter.api.Test;

class CanonicalLedgerProductionWiringTest {

    @Test
    void organizeStageRequiresCanonicalAssemblerInjection() throws Exception {
        var field = OrganizeStage.class.getDeclaredField("canonicalLedgerAssembler");

        assertTrue(Modifier.isFinal(field.getModifiers()));
        assertTrue(Modifier.isFinal(OrganizeStage.class.getDeclaredField("caseDomainOrchestrator").getModifiers()));
    }
}
