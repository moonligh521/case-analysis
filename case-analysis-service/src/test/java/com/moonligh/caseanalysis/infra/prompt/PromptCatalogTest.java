package com.moonligh.caseanalysis.infra.prompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.enums.DocumentTypeEnum;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptProperties;
import com.moonligh.caseanalysis.infra.caprompt.SharedLlmPromptNodes;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 起草 / 润色 / 对话提示词仅来自管理端 Catalog，不读 yml 正文。
 */
class PromptCatalogTest {

    @Test
    void civilAnswerPromptIsNotCivilComplaint() {
        PromptCatalog catalog = catalogWithAdminDrafts();

        String answer = catalog.systemPromptFor(DocumentTypeEnum.CIVIL_ANSWER.getCode());
        String complaint = catalog.systemPromptFor(DocumentTypeEnum.CIVIL_COMPLAINT.getCode());

        assertTrue(answer.contains("民事答辩状"));
        assertTrue(complaint.contains("民事起诉状"));
        assertEquals(false, complaint.equals(answer));
    }

    @Test
    void missingAdminReturnsEmpty() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog admin = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        admin.applySnapshot(Map.of());
        PromptCatalog catalog = new PromptCatalog(new PromptProperties(), admin);

        assertEquals("", catalog.systemPromptFor(DocumentTypeEnum.CIVIL_ANSWER.getCode()));
    }

    @Test
    void unknownTypeUsesEmptyWhenNoAdmin() {
        PromptCatalog catalog = new PromptCatalog(new PromptProperties());
        assertEquals("", catalog.systemPromptFor(99));
    }

    @Test
    void civilComplaintDelegatesToTypedLookup() {
        PromptCatalog catalog = catalogWithAdminDrafts();
        assertEquals(
                catalog.systemPromptFor(DocumentTypeEnum.CIVIL_COMPLAINT.getCode()),
                catalog.civilComplaintSystemPrompt());
    }

    @Test
    void adminPublishedDraftIsUsed() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog admin = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        admin.applySnapshot(Map.of(
                "WF_DOCUMENT_DRAFT",
                Map.of("DT2", new CaseAnalysisPromptCatalog.NodePrompt("管理端答辩状稿", Map.of()))));
        PromptCatalog catalog = new PromptCatalog(new PromptProperties(), admin);

        assertEquals("管理端答辩状稿", catalog.systemPromptFor(DocumentTypeEnum.CIVIL_ANSWER.getCode()));
    }

    @Test
    void polishAndChatFromSharedWorkflow() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog admin = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        admin.applySnapshot(Map.of(
                SharedLlmPromptNodes.WF_SHARED,
                Map.of(
                        SharedLlmPromptNodes.POLISH_SYSTEM,
                        new CaseAnalysisPromptCatalog.NodePrompt("润色系统稿", Map.of()),
                        SharedLlmPromptNodes.CHAT_SYSTEM,
                        new CaseAnalysisPromptCatalog.NodePrompt("对话系统稿", Map.of()))));
        PromptCatalog catalog = new PromptCatalog(new PromptProperties(), admin);

        assertEquals("润色系统稿", catalog.promptPolishSystemPrompt());
        assertEquals("对话系统稿", catalog.chatSystemPrompt());
    }

    private static PromptCatalog catalogWithAdminDrafts() {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        CaseAnalysisPromptCatalog admin = new CaseAnalysisPromptCatalog(props, new ObjectMapper());
        admin.applySnapshot(Map.of(
                "WF_DOCUMENT_DRAFT",
                Map.of(
                        "DT1", new CaseAnalysisPromptCatalog.NodePrompt("生成民事起诉状正文。", Map.of()),
                        "DT2", new CaseAnalysisPromptCatalog.NodePrompt("生成民事答辩状正文。", Map.of()),
                        "DT3", new CaseAnalysisPromptCatalog.NodePrompt("生成律师函正文。", Map.of()),
                        "DT4", new CaseAnalysisPromptCatalog.NodePrompt("生成通用法律文书草稿。", Map.of()),
                        "DT5", new CaseAnalysisPromptCatalog.NodePrompt("生成管辖权异议申请书正文。", Map.of()),
                        "DT6", new CaseAnalysisPromptCatalog.NodePrompt("生成延期举证申请书正文。", Map.of()),
                        "DT7", new CaseAnalysisPromptCatalog.NodePrompt("生成强制执行申请书正文。", Map.of()))));
        return new PromptCatalog(new PromptProperties(), admin);
    }
}
