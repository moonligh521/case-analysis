package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PaddleAiStudioOcrClientTest {

    @Test
    void parsesRealBlockCoordinatesWithoutInventingPageSize() {
        String jsonl =
                "{\"result\":{\"layoutParsingResults\":[{\"page_width\":1000,\"page_height\":1400,"
                        + "\"markdown\":{\"text\":\"人民币100元\"},\"parsing_res_list\":["
                        + "{\"block_label\":\"text\",\"block_content\":\"人民币100元\",\"block_bbox\":[10,20,210,60],\"score\":0.96}]}]}}";
        var page = PaddleAiStudioOcrClient.parseDetailedPages(jsonl).get(0);
        assertEquals(1, page.blocks().size());
        assertEquals(200, page.blocks().get(0).getBbox().getWidth());
        assertEquals(1000, page.blocks().get(0).getBbox().getPageWidth());
    }

    @Test
    void toPageRangesMergesContiguous() {
        assertEquals("1-3,5,8-10", PaddleAiStudioOcrClient.toPageRanges(List.of(1, 2, 3, 5, 8, 9, 10)));
        assertEquals("1", PaddleAiStudioOcrClient.toPageRanges(List.of(1)));
        assertEquals("2,4,6", PaddleAiStudioOcrClient.toPageRanges(List.of(6, 2, 4, 2)));
    }

    @Test
    void parseMarkdownPagesFromJsonl() {
        String jsonl =
                """
                {"result":{"layoutParsingResults":[{"markdown":{"text":"第一页"}},{"markdown":{"text":"第二页"}}]}}
                {"result":{"layoutParsingResults":[{"markdown":{"text":"第三页"}}]}}
                """;
        List<String> pages = PaddleAiStudioOcrClient.parseMarkdownPages(jsonl);
        assertEquals(List.of("第一页", "第二页", "第三页"), pages);
    }
}
