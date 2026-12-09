package com.moonligh.caseanalysis.domain.caseanalysis.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * 案情分析步骤枚举单测。
 */
class CaseAnalysisStepEnumTest {

    // 验证步骤枚举按数字码可反查
    @Test
    void stepEnumByCode() {
        // 断言 code=1 对应同步案情
        assertEquals(CaseAnalysisStepEnum.SYNC, CaseAnalysisStepEnum.getByCode(1));
        // 断言 code=2 对应案情梳理
        assertEquals(CaseAnalysisStepEnum.ORGANIZE, CaseAnalysisStepEnum.getByCode(2));
        // 断言 code=3 对应争议焦点
        assertEquals(CaseAnalysisStepEnum.DISPUTE, CaseAnalysisStepEnum.getByCode(3));
        // 断言 code=4 对应法律意见成果
        assertEquals(CaseAnalysisStepEnum.RESULT, CaseAnalysisStepEnum.getByCode(4));
    }

    // 验证空码与未知码返回 null
    @Test
    void stepEnumUnknownCode() {
        // 空输入应返回 null
        assertNull(CaseAnalysisStepEnum.getByCode(null));
        // 未知码应返回 null
        assertNull(CaseAnalysisStepEnum.getByCode(99));
    }
}
