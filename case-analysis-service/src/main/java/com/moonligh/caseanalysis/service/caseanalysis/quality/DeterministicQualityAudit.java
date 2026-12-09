package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;

/**
 * 仅在 P11 两次空/无效传输后写入 AUDIT_UNAVAILABLE WARN seed。
 * Citation / Payment / Attachment / Count / Disclaimer 等硬 Gate 仍由 runQualityGuard 共用。
 */
public final class DeterministicQualityAudit {

    private DeterministicQualityAudit() {}

    public static CaseGuardResult emptySeed() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>());
        guard.setIssues(new ArrayList<>());
        CaseGuardIssue issue = new CaseGuardIssue(
                "AUDIT_UNAVAILABLE",
                "WARN",
                "guard",
                "P11 模型审计不可用，已改用确定性 Gate；成果未重跑");
        issue.setModule("results");
        issue.setReRunHint("无需重跑 P06–P10；必要时仅重试 P11");
        guard.getIssueItems().add(issue);
        guard.getIssues().add(issue.getMessage());
        return guard;
    }
}
