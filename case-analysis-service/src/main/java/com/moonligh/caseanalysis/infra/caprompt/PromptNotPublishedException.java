package com.moonligh.caseanalysis.infra.caprompt;

public class PromptNotPublishedException extends IllegalStateException {

    public PromptNotPublishedException(String workflowCode, String aliasCode) {
        super("未发布提示词: " + workflowCode + "/" + aliasCode);
    }
}
