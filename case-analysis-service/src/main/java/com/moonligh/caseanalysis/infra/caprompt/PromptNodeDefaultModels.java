package com.moonligh.caseanalysis.infra.caprompt;

/**
 * 全链路统一 DeepSeek-V4-Flash；不再为单节点指定其它模型。
 */
public final class PromptNodeDefaultModels {

    private PromptNodeDefaultModels() {}

    /** 环节级默认百炼模型名；null 表示跟随全局对话模型。 */
    public static String bailianName(String nodeCode) {
        return null;
    }
}
