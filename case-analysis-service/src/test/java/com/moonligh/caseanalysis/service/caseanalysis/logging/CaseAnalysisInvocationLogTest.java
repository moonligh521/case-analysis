package com.moonligh.caseanalysis.service.caseanalysis.logging;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CaseAnalysisInvocationLogTest {

    @Test
    void previewTruncatesLongText() {
        String longText = "甲".repeat(400);
        String out = CaseAnalysisInvocationLog.preview(longText);
        assertTrue(out.contains("…"));
        assertTrue(out.length() < longText.length());
    }
}
