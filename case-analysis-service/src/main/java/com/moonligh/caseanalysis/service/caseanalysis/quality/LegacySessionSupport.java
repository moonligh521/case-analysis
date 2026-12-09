package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.springframework.util.StringUtils;

/** 旧会话缺少 closure 字段时的只读兼容；禁止自动 repair。 */
public final class LegacySessionSupport {

    public static final String LEGACY_CODE = "LEGACY_UNTRACEABLE";

    private LegacySessionSupport() {}

    public static boolean isLegacyUntraceable(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return true;
        }
        return !StringUtils.hasText(doc.getExecutionStatus());
    }

    public static void annotateIfLegacy(CaseAnalysisSessionDocument doc, CaseGuardResult guard) {
        if (!isLegacyUntraceable(doc) || guard == null) {
            return;
        }
        if (guard.getIssueItems().stream().anyMatch(i -> LEGACY_CODE.equals(i.getCode()))) {
            return;
        }
        guard.getIssueItems().add(new CaseGuardIssue(
                LEGACY_CODE,
                "WARN",
                "session",
                "旧会话缺少 revision/execution 字段，sourceIds 追溯能力受限；禁止自动 repair。",
                "results",
                "建议新建会话重新分析"));
    }
}
