package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class RecognitionDisplayTextTest {

    @Test
    void primaryPrefersContinuousAndStripsZoneLabels() {
        RecognitionResult r = RecognitionResult.builder()
                .continuousText("【区TABLE】\n1\ta\n\n【区PLAIN_TEXT】\n条款一")
                .digest("摘要")
                .build();
        String primary = RecognitionDisplayText.primary(r);
        assertEquals("1\ta\n\n条款一", primary);
        assertFalse(primary.contains("【区"));
    }

    @Test
    void stripInternalLabelsKeepsContent() {
        assertEquals("金额：100", RecognitionDisplayText.stripInternalLabels("【区FORM_RECEIPT】\n金额：100"));
    }

    @Test
    void fullDocumentKeepsAttachmentAndPageBoundariesInPageOrder() {
        RecognitionResult r = RecognitionResult.builder()
                .fileName("合同.pdf")
                .pageTotal(2)
                .continuousText("不应作为完整回填来源")
                .pages(List.of(
                        RecognizedPage.builder().pageNo(2).mergedText("第二页内容").build(),
                        RecognizedPage.builder().pageNo(1).mergedText("【区PLAIN_TEXT】\n第一页内容").build()))
                .build();

        String text = RecognitionDisplayText.fullDocument("合同.pdf", r);

        assertTrue(text.startsWith("【附件：合同.pdf｜第 1/2 页】\n第一页内容"));
        assertTrue(text.contains("【附件：合同.pdf｜第 2/2 页】\n第二页内容"));
        assertTrue(text.indexOf("第一页内容") < text.indexOf("第二页内容"));
        assertFalse(text.contains("不应作为完整回填来源"));
    }
}
