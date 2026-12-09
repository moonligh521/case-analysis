package com.moonligh.caseanalysis.infra.caprompt;

import java.time.Instant;

public record PromptSnapshot(
        String workflowCode,
        String aliasCode,
        String versionNo,
        String promptHash,
        String systemPrompt,
        String userPrompt,
        Long modelId,
        Instant publishedAt,
        String userAliasCode,
        String userVersionNo) {

    /** 兼容旧调用：旧节点只有 system 版本。 */
    public PromptSnapshot(
            String workflowCode, String aliasCode, String versionNo, String promptHash,
            String systemPrompt, String userPrompt, Long modelId, Instant publishedAt) {
        this(workflowCode, aliasCode, versionNo, promptHash, systemPrompt, userPrompt,
                modelId, publishedAt, "", "");
    }

    /** 审计字段保持单列兼容，同时完整表达 system + user 两个版本。 */
    public String traceAliasCode() {
        return userAliasCode == null || userAliasCode.isBlank() ? aliasCode : aliasCode + "+" + userAliasCode;
    }

    public String traceVersionNo() {
        return userVersionNo == null || userVersionNo.isBlank() ? versionNo : versionNo + "+" + userVersionNo;
    }
}
