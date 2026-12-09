package com.moonligh.caseanalysis.common.skills;

import java.time.Instant;

/**
 * 已发布 Prompt 的不可变快照。运行中的 session 钉扎此对象，不随 catalog refresh 漂移。
 */
public record PromptSnapshot(
        String workflowCode,
        String nodeCode,
        String versionNo,
        String promptHash,
        String systemPrompt,
        String userPrompt,
        Long modelId,
        Instant publishedAt) {

    public PromptSnapshot {
        workflowCode = workflowCode == null ? "" : workflowCode;
        nodeCode = nodeCode == null ? "" : nodeCode;
        versionNo = versionNo == null ? "" : versionNo;
        promptHash = promptHash == null ? "" : promptHash;
        systemPrompt = systemPrompt == null ? "" : systemPrompt;
        userPrompt = userPrompt == null ? "" : userPrompt;
    }
}
