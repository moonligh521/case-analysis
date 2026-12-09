package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class PdfPlainTextWindowExpanderTest {

    @Test
    void expandsLongPlainTextPage() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            sb.append("甲方应当依照合同第").append(i).append("条履行付款义务。");
        }
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(3)
                .route(PageRoute.TEXT)
                .status(PageRecognizeStatus.SUCCESS)
                .nativeText(sb.toString())
                .mergedText(sb.toString())
                .layoutKind(PageLayoutKind.PLAIN_TEXT)
                .build();
        OcrProperties props = new OcrProperties();
        props.setPdfTextSectionChars(400);
        props.setPdfTextSectionOverlapChars(80);
        List<RecognizedPage> out = PdfPlainTextWindowExpander.expand(List.of(page), props);
        assertTrue(out.size() >= 2);
        assertEquals(3, out.get(0).getPageNo());
        assertTrue(out.get(0).getMergedText().contains("第3页·段"));
        assertTrue(out.get(1).getMergedText().contains("段2"));
    }

    @Test
    void doesNotExpandTable() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            sb.append("| a | b |\n");
        }
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(1)
                .route(PageRoute.TEXT)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText(sb.toString())
                .layoutKind(PageLayoutKind.TABLE)
                .build();
        assertEquals(1, PdfPlainTextWindowExpander.expand(List.of(page), new OcrProperties()).size());
    }

    @Test
    void stitchDropsOverlap() {
        String a = "前文。付款条件成就后三十日内支付货款。";
        String b = "【第1页·段2/2】\n付款条件成就后三十日内支付货款。并交付验收材料。";
        String joined = DocumentTextStitcher.appendWithOverlapDrop(a, b);
        assertTrue(joined.contains("并交付验收材料"));
        assertTrue(joined.indexOf("付款条件成就后三十日内支付货款")
                == joined.lastIndexOf("付款条件成就后三十日内支付货款"));
    }
}
