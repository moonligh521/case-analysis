package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class OcrBlockTextRebuilderTest {

    @Test
    void rebuildsRowsFromBboxesPreferringReadingOrder() {
        List<OcrTextBlock> blocks = List.of(
                block("单价", 200, 10, 40, 12, 2),
                block("序号", 10, 10, 40, 12, 0),
                block("名称", 80, 10, 60, 12, 1),
                block("1", 10, 40, 20, 12, 3),
                block("展品A", 80, 40, 80, 12, 4),
                block("100", 200, 40, 40, 12, 5));
        String text = OcrBlockTextRebuilder.toPlainText(blocks);
        assertTrue(text.contains("序号"));
        assertTrue(text.contains("展品A"));
        String[] lines = text.split("\\R");
        assertEquals(2, lines.length);
        assertTrue(lines[0].contains("序号") && lines[0].contains("名称") && lines[0].contains("单价"));
        assertTrue(lines[1].contains("1") && lines[1].contains("展品A") && lines[1].contains("100"));
    }

    @Test
    void emptyBlocksReturnsEmpty() {
        assertEquals("", OcrBlockTextRebuilder.toPlainText(List.of()));
        assertEquals("", OcrBlockTextRebuilder.toPlainText(null));
    }

    private static OcrTextBlock block(String text, int x, int y, int w, int h, int order) {
        return OcrTextBlock.builder()
                .blockId("b" + order)
                .pageNo(1)
                .rawText(text)
                .normalizedText(text)
                .readingOrder(order)
                .bbox(BoundingBox.builder()
                        .x((double) x)
                        .y((double) y)
                        .width((double) w)
                        .height((double) h)
                        .pageWidth(400)
                        .pageHeight(600)
                        .build())
                .build();
    }
}
