package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;

/**
 * 案情分析「三阶段」中的单阶段契约。
 * <p>整体方案：3 阶段 Agent + 5 成果 Agent + 1 质检 Guard。
 * 本接口对应三阶段之一（同步 / 梳理 / 争议焦点），由用户点击「下一步」触发。
 */
public interface CaseAnalysisStage {

    /** 本阶段对应的步骤枚举（SYNC / ORGANIZE / DISPUTE） */
    CaseAnalysisStepEnum step();

    /** 执行本阶段：调用对应 Agent，写回会话并落库 */
    void run(CaseAnalysisContext ctx);
}
