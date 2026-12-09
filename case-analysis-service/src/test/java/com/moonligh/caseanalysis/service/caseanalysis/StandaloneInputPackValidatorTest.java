package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import com.moonligh.caseanalysis.material.MaterialPageView;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class StandaloneInputPackValidatorTest {

    private final StandaloneInputPackValidator validator = new StandaloneInputPackValidator();

    @Test
    void rejectsUnconfirmedSelectedMaterial() {
        StandaloneInputPack pack = pack(
                "事件经过", "诉讼目标",
                List.of(MaterialArtifactEntry.included(
                        "a1", "ocr:1", null, false, "合同正文",
                        List.of(new MaterialPageQualityView(1, "SUCCESS", "合同正文", 0.9, false)))),
                List.of());

        LegalAiException error = assertThrows(LegalAiException.class, () -> validator.validate(pack));

        assertEquals("OCR_NOT_CONFIRMED", error.getErrorCode());
    }

    @Test
    void rejectsConfirmedMaterialWithoutP02Facts() {
        StandaloneInputPack pack = pack(
                "事件经过", "诉讼目标",
                List.of(MaterialArtifactEntry.included(
                        "a1", "ocr:1", "c1", true, "合同正文",
                        List.of(new MaterialPageQualityView(1, "SUCCESS", "合同正文", 0.9, false)))),
                List.of());

        LegalAiException error = assertThrows(LegalAiException.class, () -> validator.validate(pack));

        assertEquals("P02_NOT_READY", error.getErrorCode());
    }

    @Test
    void missingExpectedEvidenceRemainsPendingInsteadOfHardFailure() {
        StandaloneInputPack base = pack(
                "甲公司请求乙公司支付货款", "付款责任",
                List.of(),
                List.of(new com.moonligh.caseanalysis.material.CaseMaterialFactSet.CaseMaterialFact(
                        "f1", "EVENT", "delivery", java.util.Map.of(), List.of())));
        StandaloneInputPack pack = new StandaloneInputPack(
                base.sessionId(), base.inputRevision(), base.createdAt(), base.summary(), base.analysisFocus(),
                base.ourRole(), base.goal(), base.p02Readiness(), base.artifacts(), base.materialFacts(),
                base.conflicts(), base.missingThemes(), base.warnings(),
                List.of("缺少付款凭证", "终验材料待补"), base.sourceRefs());

        assertDoesNotThrow(() -> validator.validate(pack));
    }

    @Test
    void completedP02WithOnlyMissingThemesIsStillAUsablePendingPack() {
        MaterialArtifactEntry artifact = MaterialArtifactEntry.included(
                "a1", "ocr:1", "c1", true, "采购合同仅记载双方和标的。",
                List.of(new MaterialPageQualityView(1, "SUCCESS", "采购合同仅记载双方和标的。", 0.9, false)));
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "1", Instant.now(), "甲公司请求乙公司履行合同", "履行责任",
                "", "", "CASE_BLOCKED", List.of(artifact), List.of(), List.of(),
                List.of("PAYMENT", "ACCEPTANCE"), List.of(), List.of(), List.of());

        assertDoesNotThrow(() -> validator.validate(pack));
    }

    @Test
    void incompleteP02CannotBeDisguisedByUnreadableMessages() {
        MaterialArtifactEntry artifact = MaterialArtifactEntry.included(
                "a1", "ocr:1", "c1", true, "确认合同",
                List.of(new MaterialPageQualityView(1, "SUCCESS", "确认合同", 0.9, false)));
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid", "1", Instant.now(), "已交付设备", "付款责任", "原告", "请求付款",
                "PENDING", List.of(artifact), List.of(), List.of(), List.of(), List.of(),
                List.of("付款凭证待补"), List.of());

        LegalAiException error = assertThrows(LegalAiException.class, () -> validator.validate(pack));

        assertEquals("P02_NOT_READY", error.getErrorCode());
    }

    @Test
    void materialFactsCannotBypassMissingAnalysisGoal() {
        StandaloneInputPack pack = structuredPack(
                "CASE_READY", "", "", "", "",
                List.of(new com.moonligh.caseanalysis.material.CaseMaterialFactSet.CaseMaterialFact(
                        "f1", "EVENT", "delivery", java.util.Map.of(), List.of())),
                List.of());

        LegalAiException error = assertThrows(LegalAiException.class, () -> validator.validate(pack));

        assertEquals("MINIMUM_INPUT_MISSING", error.getErrorCode());
    }

    @Test
    void rejectsWhenNeitherNarrativeNorReadableCoreMaterialProvidesMinimumInput() {
        StandaloneInputPack pack = pack("", "", List.of(), List.of());

        LegalAiException error = assertThrows(LegalAiException.class, () -> validator.validate(pack));

        assertEquals("MINIMUM_INPUT_MISSING", error.getErrorCode());
    }

    private static StandaloneInputPack pack(
            String summary,
            String focus,
            List<MaterialArtifactEntry> artifacts,
            List<com.moonligh.caseanalysis.material.CaseMaterialFactSet.CaseMaterialFact> facts) {
        String readiness = artifacts.isEmpty() ? "NOT_CREATED" : (facts.isEmpty() ? "PENDING" : "CASE_READY");
        return new StandaloneInputPack(
                "sid", "1", Instant.now(), summary, focus, "原告", "请求裁判", readiness,
                artifacts, facts, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static StandaloneInputPack structuredPack(
            String readiness,
            String ourRole,
            String goal,
            String summary,
            String focus,
            List<com.moonligh.caseanalysis.material.CaseMaterialFactSet.CaseMaterialFact> facts,
            List<String> unreadable) {
        return new StandaloneInputPack(
                "sid", "1", Instant.now(), summary, focus, ourRole, goal, readiness,
                List.of(), facts, List.of(), List.of(), List.of(), unreadable, List.of());
    }
}
