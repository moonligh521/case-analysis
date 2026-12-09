package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TableOcrPostProcessorTest {

    @Test
    void joinsContinuationWithoutLeadingIndex() {
        String raw = "1\t地球模型\t金额77000\n元整\t套";
        String out = TableOcrPostProcessor.joinBrokenRows(raw);
        assertEquals(1, out.split("\\R").length, out);
        assertTrue(out.contains("77000元整"), out);
    }

    @Test
    void keepsNewIndexedRowSeparate() {
        String raw = "1\tA\t100\n2\tB\t200";
        String out = TableOcrPostProcessor.joinBrokenRows(raw);
        assertEquals(2, out.split("\\R").length);
        assertTrue(out.contains("1\tA"));
        assertTrue(out.contains("2\tB"));
    }

    @Test
    void looksLikeNewRowDetectsTableHeader() {
        assertTrue(TableOcrPostProcessor.looksLikeNewRow("【表】清单"));
        assertTrue(TableOcrPostProcessor.looksLikeNewRow("3\t火箭\t1"));
        assertFalse(TableOcrPostProcessor.looksLikeNewRow("主体高约2米，直径1米"));
    }
}
