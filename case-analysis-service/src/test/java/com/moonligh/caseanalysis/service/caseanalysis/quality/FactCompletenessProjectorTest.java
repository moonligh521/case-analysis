package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.junit.jupiter.api.Test;

class FactCompletenessProjectorTest {

    @Test
    void contractDispute2FixtureProjectsSubjectPricePerformanceAndBreach() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentFactPackNames(List.of(
                "采购合同.pdf", "验收单.pdf", "酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf", "催款项目信息表（合肥某公司）苏州创科.xlsx"));
        sync.setAttachmentFactPacks(List.of(
                "{\"attachmentId\":\"a1\",\"facts\":[{\"factId\":\"f1\",\"type\":\"PAYMENT\"}]}",
                "{\"attachmentId\":\"a2\",\"facts\":[{\"factId\":\"f2\",\"type\":\"ACCEPTANCE\"}]}",
                "{\"attachmentId\":\"a3\",\"facts\":[{\"factId\":\"f3\",\"type\":\"ACCEPTANCE\"}]}",
                "{\"attachmentId\":\"a4\",\"facts\":[{\"factId\":\"f4\",\"type\":\"PAYMENT\"}]}"));

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPlaintiffs(List.of("苏州某公司"));
        organize.setDefendants(List.of("合肥某公司"));
        organize.setFacts(List.of(
                "[材料:采购合同.pdf · p.2] 合同总价1,452,803元",
                "[用户陈述] 对方尚欠1,016,962.1元",
                "[材料:验收单.pdf · p.1] 到货验收完成"));
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setAmount("435840.90");
        organize.setPaymentPhases(List.of(phase, phase, phase, phase));

        var report = new FactCompletenessProjector(new AttachmentEvidenceCatalog())
                .project(sync, organize, List.of());

        assertFalse(report.getItems().stream().anyMatch(i -> "CONTRACT_SUBJECT".equals(i.getKey()) && "MISSING".equals(i.getStatus())));
        assertFalse(report.getItems().stream().anyMatch(i -> "PRICE".equals(i.getKey()) && "MISSING".equals(i.getStatus())));
        assertEquals("COMPLETE", report.getItems().stream().filter(i -> "PAYMENT_PLAN".equals(i.getKey())).findFirst().orElseThrow().getStatus());
        assertFalse(report.getItems().stream().anyMatch(i -> "PERFORMANCE".equals(i.getKey()) && "MISSING".equals(i.getStatus())));
        assertEquals("PARTIAL", report.getItems().stream().filter(i -> "BREACH".equals(i.getKey())).findFirst().orElseThrow().getStatus());
    }
}
