package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseAnalysisStageRunnerTest {

    @Test
    void runsOnlyTargetStage() {
        CaseAnalysisStage sync = mock(CaseAnalysisStage.class);
        CaseAnalysisStage organize = mock(CaseAnalysisStage.class);
        when(sync.step()).thenReturn(CaseAnalysisStepEnum.SYNC);
        when(organize.step()).thenReturn(CaseAnalysisStepEnum.ORGANIZE);

        CaseAnalysisStageRunner runner = new CaseAnalysisStageRunner(List.of(sync, organize));
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        runner.run(CaseAnalysisStepEnum.SYNC, ctx);

        verify(sync).run(ctx);
        verify(organize, never()).run(ctx);
    }

    @Test
    void unknownStepThrows() {
        CaseAnalysisStageRunner runner = new CaseAnalysisStageRunner(List.of());
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> runner.run(CaseAnalysisStepEnum.SYNC, new CaseAnalysisContext()));
        assertTrue(ex.getMessage().contains("未注册阶段"));
    }
}
