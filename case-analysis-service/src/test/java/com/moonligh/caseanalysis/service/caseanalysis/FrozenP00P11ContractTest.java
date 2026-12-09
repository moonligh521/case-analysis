package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.execution.ExecutionSpanCatalog;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** R0：P00–P11 冻结契约。重构不得改变可用 action、顺序与 P11 发布权。 */
class FrozenP00P11ContractTest {

    @Test
    void nextStepActionsRemainTheThreeProductMoves() {
        assertEquals(
                List.of("STEP1_NEXT", "STEP2_NEXT", "STEP3_NEXT"),
                Arrays.stream(CaseAnalysisNextStepAction.values()).map(Enum::name).toList());
    }

    @Test
    void nextStepNodesStayP03ThenP04P05ThenP06ToP11() {
        assertEquals(List.of("P03"), CaseAnalysisNextStepService.nodes(CaseAnalysisNextStepAction.STEP1_NEXT));
        assertEquals(List.of("P04", "P05"), CaseAnalysisNextStepService.nodes(CaseAnalysisNextStepAction.STEP2_NEXT));
        assertEquals(
                List.of("P06", "P07", "P08", "P09", "P10", "P11"),
                CaseAnalysisNextStepService.nodes(CaseAnalysisNextStepAction.STEP3_NEXT));
    }

    @Test
    void frontendStepsRemainSyncOrganizeDisputeResult() {
        assertEquals(
                List.of("SYNC", "ORGANIZE", "DISPUTE", "RESULT"),
                Arrays.stream(CaseAnalysisStepEnum.values()).map(Enum::name).toList());
    }

    @Test
    void observationSpansAreNotNextStepActionsOrFrontendSteps() {
        Set<String> actions = Arrays.stream(CaseAnalysisNextStepAction.values())
                .map(Enum::name)
                .collect(Collectors.toSet());
        Set<String> steps = Arrays.stream(CaseAnalysisStepEnum.values())
                .map(Enum::name)
                .collect(Collectors.toSet());
        for (String stage : ExecutionSpanCatalog.ALL_STAGE_CODES) {
            assertFalse(actions.contains(stage), stage);
            assertFalse(steps.contains(stage), stage);
        }
        assertTrue(ExecutionSpanCatalog.isKnown("QUERY_PLAN"));
        assertTrue(ExecutionSpanCatalog.isKnown("FINALIZE_PUBLISH"));
        assertFalse(ExecutionSpanCatalog.isKnown("STEP1_NEXT"));
    }
}
