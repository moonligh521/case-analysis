package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialElementConsumerTest {

    @Test
    void appendsTableWhenMissingFromDigest() {
        String md = "| 品名 | 数量 |\n| --- | --- |\n| 钢材 | 10 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .digest("【已识别摘录】\n合同首部当事人。")
                .elements(List.of(PageElement.builder()
                        .elementId("e1")
                        .pageNo(2)
                        .kind(PageLayoutKind.TABLE)
                        .tableMarkdown(md)
                        .text(md)
                        .status(PageRecognizeStatus.SUCCESS)
                        .build()))
                .build();
        OcrProperties props = new OcrProperties();
        props.setElementConsumeEnabled(true);
        String out = MaterialElementConsumer.appendMissing(
                "【已识别摘录】\n合同首部当事人。", r, 800, props);
        assertTrue(out.contains("结构元素·TABLE"));
        assertTrue(out.contains("钢材"));
        assertTrue(out.contains("e1"));
    }

    @Test
    void skipsWhenTableAlreadyInBody() {
        String md = "| A | B |\n| --- | --- |\n| 1 | 2 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .elements(List.of(PageElement.builder()
                        .elementId("e1")
                        .pageNo(1)
                        .kind(PageLayoutKind.TABLE)
                        .tableMarkdown(md)
                        .text(md)
                        .status(PageRecognizeStatus.SUCCESS)
                        .build()))
                .build();
        String body = "摘要含表：\n" + md;
        String out = MaterialElementConsumer.appendMissing(body, r, 800, new OcrProperties());
        assertEquals(body, out);
    }

    @Test
    void listAndGet() {
        PageElement el = PageElement.builder()
                .elementId("r1")
                .pageNo(1)
                .kind(PageLayoutKind.TABLE)
                .text("| x |")
                .status(PageRecognizeStatus.SUCCESS)
                .build();
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .elements(List.of(
                        el,
                        PageElement.builder()
                                .elementId("p1")
                                .pageNo(2)
                                .kind(PageLayoutKind.PLAIN_TEXT)
                                .text("普通段")
                                .status(PageRecognizeStatus.SUCCESS)
                                .build()))
                .build();
        assertEquals(1, MaterialElementConsumer.list(r).size());
        assertEquals("r1", MaterialElementConsumer.get(r, "r1").getElementId());
        assertFalse(MaterialElementConsumer.list(r).stream()
                .anyMatch(e -> e.getKind() == PageLayoutKind.PLAIN_TEXT));
    }
}
