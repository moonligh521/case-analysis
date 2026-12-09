package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.TabExecutionResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecoveryRecorderTest {

    private final RecoveryRecorder recorder = new RecoveryRecorder();

    @Test
    void persistsAttemptDetailsForP03ToP11() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        for (String node : List.of("P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11")) {
            recorder.record(doc, node, "rr-31", "MODEL_OUTPUT", "EMPTY",
                    List.of(RecoveryRecord.RecoveryAttempt.of("ORIGINAL", "EMPTY_RESPONSE"),
                            RecoveryRecord.RecoveryAttempt.of("RULE_RECOVERY", "SUCCESS")),
                    RecoveryRecorder.RULE_BASED_OK, node + " 规则恢复");
        }
        assertEquals(9, doc.getRecoveryRecords().size());
        RecoveryRecord p06 = doc.getRecoveryRecords().get(3);
        assertEquals("P06", p06.getNode());
        assertEquals(2, p06.getAttemptDetails().size());
        assertEquals(2, p06.getAttempts());
        assertEquals(RecoveryRecorder.RULE_BASED_OK, p06.getFinalStatus());
    }

    @Test
    void mapsLegacyFallbackOkToTypedFinalStatus() {
        assertEquals(RecoveryRecorder.RULE_BASED_OK,
                RecoveryRecorder.mapFromFallback(TabExecutionResult.FALLBACK_OK, "HANDLER"));
        assertEquals(RecoveryRecorder.TECHNICAL_FAILED,
                RecoveryRecorder.mapFromFallback(TabExecutionResult.FALLBACK_OK, "MCP"));
        assertNotEquals(TabExecutionResult.FALLBACK_OK,
                RecoveryRecorder.normalize(TabExecutionResult.FALLBACK_OK));
    }
}
