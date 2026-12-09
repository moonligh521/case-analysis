package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;

class AttachmentCoverageGateTest {

    private final AttachmentCoverageGate gate =
            new AttachmentCoverageGate(new AttachmentLedgerResolver(new CaseAnalysisClosureProperties()));

    @Test
    void blocksWhenConfirmedAttachmentMissingFromEvidenceLedger() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of(
                "【采购合同.pdf】页段原子事实已持久化",
                "【验收单.pdf】到货验收事实已持久化"));
        sync.setAttachmentFactPacks(List.of(
                """
                {"attachmentId":"att-contract","facts":[{"factId":"fact-31","type":"PAYMENT","pageFrom":3}]}
                """,
                """
                {"attachmentId":"att-accept","facts":[{"factId":"fact-a1","type":"ACCEPTANCE","pageFrom":1}]}
                """));

        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getEvidence().setExisting(List.of(Map.of("name", "采购合同.pdf")));

        CaseGuardResult guard = new CaseGuardResult();
        gate.enforce(sync, results, guard);

        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "ATTACHMENT_FACT_LOST".equals(i.getCode())));
        // EXTERNAL_EVIDENCE：展示阻断，不进入自动 rerunPlan
        assertTrue(RepairPlanner.enrichPlan(guard).isEmpty());
    }
}
