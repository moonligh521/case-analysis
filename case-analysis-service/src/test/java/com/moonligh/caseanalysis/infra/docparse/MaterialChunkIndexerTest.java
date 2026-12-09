package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialChunkIndexerTest {

    @Test
    void indexesContinuousTextWithOverlap() {
        OcrProperties props = new OcrProperties();
        props.setChunkSizeChars(100);
        props.setChunkOverlapChars(20);
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            longText.append("合同条款第").append(i).append("条内容若干字填充。");
        }
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .continuousText(longText.toString())
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText(longText.toString())
                        .build()))
                .build();
        List<MaterialChunk> chunks = MaterialChunkIndexer.index(r, props);
        assertTrue(chunks.size() >= 2);
        assertEquals(1, chunks.get(0).getPageFrom());
    }

    @Test
    void retrieveRanksMatchingChunkHigher() {
        OcrProperties props = new OcrProperties();
        props.setChunkSizeChars(80);
        props.setChunkOverlapChars(10);
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .continuousText("普通说明文字没有关键信息。另有条款：借款金额500000元应当返还。")
                .pages(List.of(
                        RecognizedPage.builder()
                                .pageNo(1)
                                .route(PageRoute.TEXT)
                                .status(PageRecognizeStatus.SUCCESS)
                                .mergedText("普通说明文字没有关键信息。")
                                .build(),
                        RecognizedPage.builder()
                                .pageNo(2)
                                .route(PageRoute.TEXT)
                                .status(PageRecognizeStatus.SUCCESS)
                                .mergedText("另有条款：借款金额500000元应当返还。")
                                .build()))
                .build();
        r = r.toBuilder().chunks(MaterialChunkIndexer.index(r, props)).build();
        List<MaterialChunk> hits = MaterialChunkIndexer.retrieve(r, "500000元 借款", 2, props);
        assertFalse(hits.isEmpty());
        assertTrue(hits.get(0).getText().contains("500000") || hits.get(0).getPageFrom() == 2);
    }

    @Test
    void appendRetrievedSkipsAlreadyPresent() {
        String body = "借款金额500000元应当返还。";
        List<MaterialChunk> hits = List.of(MaterialChunk.builder()
                .chunkId("c1")
                .pageFrom(2)
                .pageTo(2)
                .text("借款金额500000元应当返还。补充一句。")
                .build());
        String out = MaterialChunkIndexer.appendRetrieved(body, hits, 500);
        // prefix overlap → skip
        assertEquals(body, out);
    }

    @Test
    void indexesTableChunkWithSemanticType() {
        OcrProperties props = new OcrProperties();
        props.setChunkSizeChars(200);
        props.setChunkOverlapChars(20);
        props.setSemanticCaseRulesEnabled(false);
        String md = "| 日期 | 金额 |\n| --- | --- |\n| 5/1 | 100000元 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .continuousText(md)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(12)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.TABLE)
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
        List<MaterialChunk> chunks = MaterialChunkIndexer.index(r, props);
        assertFalse(chunks.isEmpty());
        MaterialChunk c0 = chunks.get(0);
        assertEquals("TABLE_BLOCK", c0.getSemanticType());
        assertEquals("table-12-01", c0.getElementId());
        assertEquals("TABLE", c0.getElementType());
    }

    @Test
    void caseRulesMarkContractClause() {
        OcrProperties props = new OcrProperties();
        props.setChunkSizeChars(400);
        props.setChunkOverlapChars(20);
        props.setSemanticCaseRulesEnabled(true);
        String text = "第三条 违约责任：逾期付款的，应当支付违约金。";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .continuousText(text)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.PLAIN_TEXT)
                        .mergedText(text)
                        .build()))
                .build();
        List<MaterialChunk> chunks = MaterialChunkIndexer.index(r, props);
        assertEquals("CONTRACT_CLAUSE", chunks.get(0).getSemanticType());
    }
}
