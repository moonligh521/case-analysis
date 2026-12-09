package com.moonligh.caseanalysis.infra.caprompt;

import java.util.Map;

/**
 * 材料 / OCR 提示词入口。实现可在 analysis，调用方不得依赖案情节点契约。
 */
public interface MaterialPromptCatalog {

    String materialPrompt(String alias);

    PromptSnapshot materialSnapshot(String systemAlias, String userAlias, Map<String, String> vars);

    /** 文书起草 OCR 按文书类型取稿；材料链路可返回空。 */
    default String documentOcrPrompt(Integer documentType) {
        return "";
    }
}
