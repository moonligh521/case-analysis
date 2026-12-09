package com.moonligh.caseanalysis.infra.prompt;

import com.moonligh.caseanalysis.domain.document.enums.DocumentTypeEnum;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.SharedLlmPromptNodes;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按场景读取系统提示词（正文来自管理端 / legal_prompt_fallback，不读 Java 内嵌稿）。
 */
@Log4j2
@Component
public class PromptCatalog {

    private final PromptProperties promptProperties;
    private final CaseAnalysisPromptCatalog caseAnalysisPromptCatalog;

    public PromptCatalog(PromptProperties promptProperties) {
        this(promptProperties, null);
    }

    @Autowired
    public PromptCatalog(
            PromptProperties promptProperties,
            @Autowired(required = false) CaseAnalysisPromptCatalog caseAnalysisPromptCatalog) {
        this.promptProperties = promptProperties;
        this.caseAnalysisPromptCatalog = caseAnalysisPromptCatalog;
    }

    /**
     * 当前启用的提示词版本号。
     */
    public String currentVersion() {
        String v = promptProperties.getVersion();
        return StringUtils.hasText(v) ? v.trim() : "unknown";
    }

    /**
     * 通用对话系统提示词。
     */
    public String chatSystemPrompt() {
        String admin = shared(SharedLlmPromptNodes.CHAT_SYSTEM);
        if (StringUtils.hasText(admin)) {
            return admin;
        }
        log.warn("未配置对话系统提示词，alias={}", SharedLlmPromptNodes.CHAT_SYSTEM);
        return "";
    }

    /**
     * 按文书类型取起草系统提示词。仅管理端；缺配置返回空，禁止 yml/Java 偷用起诉状。
     */
    public String systemPromptFor(Integer documentType) {
        String admin = adminSystem(documentType);
        if (StringUtils.hasText(admin)) {
            return admin;
        }
        DocumentTypeEnum type = DocumentTypeEnum.getByCode(documentType);
        log.warn(
                "未配置{}起草系统提示词，documentType={}",
                type == null ? "未知文书" : type.getDesc(),
                documentType);
        return "";
    }

    /**
     * 民事起诉状起草系统提示词。
     */
    public String civilComplaintSystemPrompt() {
        return systemPromptFor(DocumentTypeEnum.CIVIL_COMPLAINT.getCode());
    }

    /**
     * 起草输入框「问题润色」系统提示词。
     */
    public String promptPolishSystemPrompt() {
        String admin = shared(SharedLlmPromptNodes.POLISH_SYSTEM);
        if (StringUtils.hasText(admin)) {
            return admin;
        }
        log.warn("未配置问题润色系统提示词，alias={}", SharedLlmPromptNodes.POLISH_SYSTEM);
        return "";
    }

    private String shared(String alias) {
        if (caseAnalysisPromptCatalog == null) {
            return "";
        }
        try {
            return caseAnalysisPromptCatalog.sharedPrompt(alias);
        } catch (Exception e) {
            log.warn("读取共享提示词失败 alias={}：{}", alias, e.getMessage());
            return "";
        }
    }

    private String adminSystem(Integer documentType) {
        if (caseAnalysisPromptCatalog == null) {
            return "";
        }
        try {
            return caseAnalysisPromptCatalog.documentDraftSystem(documentType);
        } catch (Exception e) {
            log.warn("读取管理端起草提示词失败：{}", e.getMessage());
            return "";
        }
    }
}
