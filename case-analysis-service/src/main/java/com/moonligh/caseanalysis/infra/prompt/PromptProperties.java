package com.moonligh.caseanalysis.infra.prompt;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 系统提示词配置，对应 prompts/legal-ai-prompts.yml。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.prompts")
public class PromptProperties {

    /** 提示词总版本号（每次生成落库，便于回滚对照） */
    private String version = "2026-07-25.1";

    /** 通用对话提示词 */
    private Chat chat = new Chat();

    /** 文书起草提示词 */
    private DocumentDraft documentDraft = new DocumentDraft();

    /** 问题润色提示词（yml：prompt-polish） */
    private ScenePrompt promptPolish = new ScenePrompt();

    /**
     * 对话场景。
     */
    @Data
    public static class Chat {
        /** 系统提示词 */
        private String system = "";
    }

    /**
     * 文书起草场景。
     */
    @Data
    public static class DocumentDraft {
        /** 民事起诉状（yml：civil-complaint） */
        private ScenePrompt civilComplaint = new ScenePrompt();
        /** 民事答辩状（yml：civil-answer） */
        private ScenePrompt civilAnswer = new ScenePrompt();
        /** 律师函（yml：lawyer-letter） */
        private ScenePrompt lawyerLetter = new ScenePrompt();
        /** 通用法律文书草稿 code=4（yml：general-draft） */
        private ScenePrompt generalDraft = new ScenePrompt();
        /** 管辖权异议申请书（yml：jurisdiction-objection） */
        private ScenePrompt jurisdictionObjection = new ScenePrompt();
        /** 延期举证申请书（yml：extend-evidence） */
        private ScenePrompt extendEvidence = new ScenePrompt();
        /** 强制执行申请书（yml：enforcement-application） */
        private ScenePrompt enforcementApplication = new ScenePrompt();
    }

    /**
     * 单个场景的提示词。
     */
    @Data
    public static class ScenePrompt {
        /** 系统提示词 */
        private String system = "";
    }
}
