package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeFactSeedGuardTest {

    @Test
    void migratesConflictFactLinesToPendingCheck() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setFacts(new ArrayList<>(List.of(
                "2024年签订采购合同",
                "冲突与待核信息：盖章页空白、项目名称不一致",
                "OCR 页码异常",
                "被告欠付货款50万")));
        OrganizeFactSeedGuard.apply(snap);
        assertEquals(2, snap.getFacts().size());
        assertFalse(snap.getFacts().stream().anyMatch(f -> f.startsWith("冲突") || f.startsWith("OCR")));
        assertTrue(snap.getPendingCheckItems().stream().anyMatch(p -> "CONFLICT".equals(p.getKind())));
        assertTrue(snap.getPendingCheckItems().stream().anyMatch(p -> "USER_INPUT_REQUIRED".equals(p.getKind())));
    }

    @Test
    void dropsConflictLinesWithoutClearingPending() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setFacts(new ArrayList<>(List.of(
                "2024年签订采购合同",
                "冲突与待核信息：盖章页空白、项目名称不一致",
                "被告欠付货款50万")));
        snap.setPendingCheckItems(new ArrayList<>(List.of(PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97,
                "CONTRACT_PAYMENT",
                "待补项目方支付中标合同总价款97%的凭证",
                "影响第3期付款",
                "test"))));
        OrganizeFactSeedGuard.apply(snap);
        assertEquals(2, snap.getFacts().size());
        assertFalse(snap.getFacts().stream().anyMatch(f -> f.startsWith("冲突")));
        assertTrue(snap.getPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PROJECT_PAYMENT_97.equals(p.getCheckId())));
    }

    @Test
    void preservesPendingInAllModes() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setFacts(new ArrayList<>(List.of("签约事实")));
        PendingCheck item = PendingCheckFactory.deterministic(
                PendingCheckIds.INVOICE_AND_DELIVERY, "INVOICE", "待补发票", "影响开票", "test");
        snap.setPendingCheckItems(new ArrayList<>(List.of(item)));
        for (String mode : List.of("NORMAL", "CACHE_HIT", "DEGRADED_EVIDENCE_GAP")) {
            snap.setOrganizeMode(mode);
            OrganizeFactSeedGuard.apply(snap);
            assertTrue(snap.getPendingCheckItems().stream()
                    .anyMatch(p -> PendingCheckIds.INVOICE_AND_DELIVERY.equals(p.getCheckId())),
                    "mode=" + mode);
        }
    }

    @Test
    void marksMissingTortElementsAsGapsOnly() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("机动车交通事故责任纠纷");
        snap.setFacts(new ArrayList<>(List.of("被告驾驶车辆与原告发生碰撞，原告受伤。")));
        OrganizeFactSeedGuard.apply(snap);
        assertTrue(snap.getPendingCheckItems() == null || snap.getPendingCheckItems().isEmpty());
        assertTrue(snap.getGaps().stream().anyMatch(x -> "侵权构成要件".equals(x.get("item"))));
    }
}
