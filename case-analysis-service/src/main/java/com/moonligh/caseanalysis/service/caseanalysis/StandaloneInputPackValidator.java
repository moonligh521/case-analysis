package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisErrorCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** STEP1_NEXT 的固定错误码预检。缺少预期证据只保留为 pending，不阻断。 */
@Component
public class StandaloneInputPackValidator {

    public void validate(StandaloneInputPack pack) {
        if (pack == null) {
            throw error(CaseAnalysisErrorCode.MINIMUM_INPUT_MISSING, "独立分析输入不能为空");
        }
        var included = pack.artifacts().stream()
                .filter(java.util.Objects::nonNull)
                .filter(entry -> !entry.excluded())
                .toList();
        if (included.stream().anyMatch(entry -> !entry.confirmed())) {
            throw error(CaseAnalysisErrorCode.OCR_NOT_CONFIRMED, "存在尚未确认 OCR 原文的材料");
        }
        if (!included.isEmpty() && !p02Complete(pack.p02Readiness())) {
            throw error(CaseAnalysisErrorCode.P02_NOT_READY, "已确认材料的页段事实尚未就绪");
        }
        boolean roleEventGoal = StringUtils.hasText(pack.ourRole())
                && StringUtils.hasText(pack.goal())
                && StringUtils.hasText(pack.summary());
        boolean readableCore = included.stream()
                .anyMatch(MaterialArtifactEntry::hasReadableLocatedConfirmedText);
        boolean materialAndAnalysisGoal =
                readableCore && (StringUtils.hasText(pack.analysisFocus()) || StringUtils.hasText(pack.goal()));
        if (!roleEventGoal && !materialAndAnalysisGoal) {
            throw error(CaseAnalysisErrorCode.MINIMUM_INPUT_MISSING, "缺少我方角色/目标/事件或可定位确认材料与分析目标");
        }
    }

    private static boolean p02Complete(String readiness) {
        return "CASE_READY".equals(readiness)
                || "CASE_READY_WITH_RISKS".equals(readiness)
                || "CASE_BLOCKED".equals(readiness);
    }

    private static LegalAiException error(CaseAnalysisErrorCode code, String message) {
        return new LegalAiException(code.name(), message);
    }
}
