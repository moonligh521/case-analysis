package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NameConsistencyAnalyzerTest {

    @Test
    void hintsNearDuplicateNames() {
        RecognizedPage a = RecognizedPage.builder()
                .pageNo(1)
                .route(PageRoute.TEXT)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("原告：李贵合（个人）签署协议")
                .build();
        RecognizedPage b = RecognizedPage.builder()
                .pageNo(2)
                .route(PageRoute.TEXT)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("被告：李贵元\n已签收物料")
                .build();
        List<String> hints = NameConsistencyAnalyzer.hints(List.of(a, b));
        assertEquals(1, hints.size());
        assertTrue(hints.get(0).contains("李贵合"));
        assertTrue(hints.get(0).contains("李贵元"));
        assertTrue(hints.get(0).contains("未自动改名"));
    }

    @Test
    void editDistanceOneSameLength() {
        assertEquals(1, NameConsistencyAnalyzer.editDistance("李贵合", "李贵元"));
        assertEquals(0, NameConsistencyAnalyzer.editDistance("李贵合", "李贵合"));
    }
}
