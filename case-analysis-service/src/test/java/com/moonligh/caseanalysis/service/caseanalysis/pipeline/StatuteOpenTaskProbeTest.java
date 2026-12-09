package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatuteOpenTaskProbeTest {

    @Test
    void openAndTerminalStates() throws Exception {
        var method = CaseAnalysisResultComposite.class.getDeclaredMethod(
                "hasOpenStatuteTasks", CaseAnalysisSessionDocument.class);
        method.setAccessible(true);

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        StatuteResolutionTask open = new StatuteResolutionTask();
        open.setState("CONTENT_RESOLVED");
        doc.setStatuteResolutionTasks(new ArrayList<>(List.of(open)));
        assertTrue((Boolean) method.invoke(null, doc));

        open.setState("CITABLE_FOR_P07");
        assertFalse((Boolean) method.invoke(null, doc));
    }
}
