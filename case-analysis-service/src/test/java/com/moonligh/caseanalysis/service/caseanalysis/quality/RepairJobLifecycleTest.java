package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RepairJobLifecycleTest {

    private final CaseAnalysisRepairJobService service = new CaseAnalysisRepairJobService();

    @Test
    void completesOnlyAfterChildRunsDrain() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("s1")
                .retrievalRunId("run1")
                .resultVersion(2)
                .build();
        CaseGuardResult guard = new CaseGuardResult();
        guard.setRerunPlan(List.of(Map.of("node", "P06")));
        CaseAnalysisRepairJob job = service.createRunningJob(doc, "RERUN:P06", guard, "repair-run");
        String repairRun = job.getParentNodeRunId();
        doc.getNodeRuns().add(NodeRunRecord.builder()
                .runId("child")
                .step("RESULTS")
                .promptNode("P06")
                .status("RUNNING")
                .startedAt(java.time.Instant.now().toString())
                .build());
        assertTruePending(doc, repairRun);
        doc.getNodeRuns().get(0).setStatus("SUCCEEDED");
        assertFalse(CaseAnalysisRepairJobService.childRunsPending(doc, repairRun));
        service.finish(doc, job.getJobId(), "SUCCEEDED", null, null, List.of("child"));
        assertNull(doc.getActiveRepairJobId());
        assertEquals(CaseAnalysisRepairJobService.EXEC_TERMINAL, doc.getExecutionStatus());
    }

    @Test
    void staleRepairMarkedManualRequired() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("s2")
                .build();
        CaseAnalysisRepairJob job = service.createRunningJob(doc, "RERUN:P08", new CaseGuardResult(), "r1");
        job.setHeartbeatAt(LocalDateTime.now().minusHours(1));
        service.reconcileStaleJobs(doc, Duration.ofMinutes(20));
        assertEquals("MANUAL_REQUIRED", job.getStatus());
        assertEquals("STALE_REPAIR", job.getErrorCode());
    }

    private static void assertTruePending(CaseAnalysisSessionDocument doc, String repairRun) {
        org.junit.jupiter.api.Assertions.assertTrue(
                CaseAnalysisRepairJobService.childRunsPending(doc, repairRun));
    }
}
