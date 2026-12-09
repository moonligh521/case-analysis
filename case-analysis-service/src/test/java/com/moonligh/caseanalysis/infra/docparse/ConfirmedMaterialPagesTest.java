package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ConfirmedMaterialPagesTest {

    @Test
    void splitsAttachmentPageMarkers() {
        String text = IntStream.rangeClosed(1, 36)
                .mapToObj(i -> "【附件：采购合同.pdf｜第 " + i + "/36 页】\n正文" + i + " 甲方乙方付款验收")
                .collect(Collectors.joining("\n"));
        List<ConfirmedMaterialPages.PageUnit> pages = ConfirmedMaterialPages.split(text);
        assertEquals(36, pages.size());
        assertEquals(1, pages.get(0).pageNo());
        assertEquals(36, pages.get(35).pageNo());
        assertTrue(pages.get(0).text().contains("正文1"));
    }

    @Test
    void splitsDigestPageMarkers() {
        String text = "【第1页·IMAGE】\na\n【第2页·IMAGE】\nb";
        List<ConfirmedMaterialPages.PageUnit> pages = ConfirmedMaterialPages.split(text);
        assertEquals(2, pages.size());
        assertEquals(1, pages.get(0).pageNo());
    }
}
