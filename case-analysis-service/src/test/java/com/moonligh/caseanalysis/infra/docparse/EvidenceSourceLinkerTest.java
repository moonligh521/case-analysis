package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceSourceLinkerTest {

    @Test
    void linksAmountToTableElement() {
        String md = "| 日期 | 金额 |\n| --- | --- |\n| 2024-05-01 | 100000元 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(12)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.TABLE)
                        .nativeQuality("GOOD")
                        .mergedText(md)
                        .build()))
                .elements(List.of(PageElement.builder()
                        .elementId("table-12-01")
                        .pageNo(12)
                        .kind(PageLayoutKind.TABLE)
                        .tableMarkdown(md)
                        .text(md)
                        .status(PageRecognizeStatus.SUCCESS)
                        .build()))
                .build();

        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setType("AMOUNT");
        snip.setText("100000元");
        List<AttachmentCriticalSnippet> list = new ArrayList<>();
        list.add(snip);

        EvidenceSourceLinker.attach(list, "att-1", r);

        assertNotNull(snip.getSource());
        assertEquals("att-1", snip.getSource().getAttachmentId());
        assertEquals(12, snip.getSource().getPageNo());
        assertEquals("table-12-01", snip.getSource().getElementId());
        assertEquals("TABLE", snip.getSource().getEvidenceType());
        assertEquals("GOOD", snip.getRecognitionQuality());
        assertEquals("UNVERIFIED", snip.getVerificationStatus());
        assertEquals(12, snip.getPage());
    }

    @Test
    void fallsBackToPageWhenNoElement() {
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(3)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .nativeQuality("THIN")
                        .mergedText("还款日期2024年5月1日应当履行。")
                        .build()))
                .build();
        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setType("DATE");
        snip.setText("2024年5月1日");
        List<AttachmentCriticalSnippet> list = new ArrayList<>(List.of(snip));
        EvidenceSourceLinker.attach(list, "a2", r);
        assertEquals("PAGE", snip.getSource().getEvidenceType());
        assertEquals(3, snip.getSource().getPageNo());
        assertTrue(snip.getRecognitionQuality().equals("THIN"));
    }
}
