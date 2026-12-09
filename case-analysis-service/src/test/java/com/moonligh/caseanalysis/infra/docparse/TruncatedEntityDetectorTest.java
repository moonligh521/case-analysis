package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TruncatedEntityDetectorTest {

    @Test
    void detectsGapBeforeYouxian() {
        assertTrue(TruncatedEntityDetector.hasTruncatedCompany("合肥 有限公司供货"));
        assertFalse(TruncatedEntityDetector.hasTruncatedCompany("合肥某某有限公司供货"));
    }

    @Test
    void detectsFormHeader() {
        assertTrue(TruncatedEntityDetector.hasFormHeader("到货验收单 验收单位：甲"));
        assertFalse(TruncatedEntityDetector.hasFormHeader("普通合同正文"));
    }

    @Test
    void looksMoreCompleteWhenPatchFixesCompany() {
        assertTrue(TruncatedEntityDetector.looksMoreComplete("合肥 有限公司", "合肥某某有限公司"));
        assertFalse(TruncatedEntityDetector.looksMoreComplete("合肥 有限公司", "合肥 有限公司"));
    }

    @Test
    void rejectsSingleCharacterCompanyInfill() {
        assertFalse(TruncatedEntityDetector.looksMoreComplete("苏州 有限公司", "苏州三有限公司"));
        assertFalse(TruncatedEntityDetector.looksMoreComplete("合肥 有限公司", "合肥某有限公司"));
    }
}
