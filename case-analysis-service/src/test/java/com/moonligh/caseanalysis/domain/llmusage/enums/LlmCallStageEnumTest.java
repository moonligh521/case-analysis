package com.moonligh.caseanalysis.domain.llmusage.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * LLM 调用环节枚举单测。
 */
class LlmCallStageEnumTest {

    // 验证按数字码可反查
    @Test
    void stageByCode() {
        assertEquals(LlmCallStageEnum.OCR_PAGE, LlmCallStageEnum.getByCode(101));
        assertEquals(LlmCallStageEnum.MATERIAL_ORGANIZE, LlmCallStageEnum.getByCode(103));
        assertEquals(LlmCallStageEnum.CA_P03, LlmCallStageEnum.getByCode(203));
        assertEquals(LlmCallStageEnum.QUERY_EMBEDDING, LlmCallStageEnum.getByCode(501));
    }

    // 空码与未知码返回 null
    @Test
    void stageUnknownCode() {
        assertNull(LlmCallStageEnum.getByCode(null));
        assertNull(LlmCallStageEnum.getByCode(12345));
    }

    // 案情分析节点码末两位即节点号
    @Test
    void caseAnalysisNodeMapsByTrailingDigits() {
        assertEquals(LlmCallStageEnum.CA_P02, LlmCallStageEnum.ofCaseAnalysisNode("P02"));
        assertEquals(LlmCallStageEnum.CA_P03, LlmCallStageEnum.ofCaseAnalysisNode("P03"));
        assertEquals(LlmCallStageEnum.CA_P11, LlmCallStageEnum.ofCaseAnalysisNode("P11"));
    }

    // 非法节点码回落 UNKNOWN，绝不抛异常：埋点不能把业务搞挂
    @Test
    void illegalNodeCodeFallsBackToUnknownInsteadOfThrowing() {
        assertEquals(LlmCallStageEnum.UNKNOWN, LlmCallStageEnum.ofCaseAnalysisNode(null));
        assertEquals(LlmCallStageEnum.UNKNOWN, LlmCallStageEnum.ofCaseAnalysisNode(""));
        assertEquals(LlmCallStageEnum.UNKNOWN, LlmCallStageEnum.ofCaseAnalysisNode("X03"));
        assertEquals(LlmCallStageEnum.UNKNOWN, LlmCallStageEnum.ofCaseAnalysisNode("PAB"));
        // P00 属提示词片段、非独立调用节点，无对应码
        assertEquals(LlmCallStageEnum.UNKNOWN, LlmCallStageEnum.ofCaseAnalysisNode("P00"));
    }

    @Test
    void caseAnalysisAndMaterialRanges() {
        assertTrue(LlmCallStageEnum.CA_P03.isCaseAnalysis());
        assertTrue(LlmCallStageEnum.CA_P11.isCaseAnalysis());
        assertFalse(LlmCallStageEnum.OCR_PAGE.isCaseAnalysis());
        assertTrue(LlmCallStageEnum.OCR_PAGE.isMaterial());
        assertTrue(LlmCallStageEnum.MATERIAL_ORGANIZE.isMaterial());
        assertFalse(LlmCallStageEnum.CA_P03.isMaterial());
    }

    @Test
    void documentDraftStages() {
        assertTrue(LlmCallStageEnum.DRAFT_BODY.isDocumentDraft());
        assertFalse(LlmCallStageEnum.CA_P03.isDocumentDraft());
        assertFalse(LlmCallStageEnum.OCR_PAGE.isDocumentDraft());
    }
}
