package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class PkuLawStatuteSearchServiceTest {

    @Test
    void parsesSemanticArticleArray() {
        PkuLawProperties props = new PkuLawProperties();
        PkuLawStatuteSearchService svc = new PkuLawStatuteSearchService(props, null, new ObjectMapper(), new PkuLawQueryCache());
        String raw = """
                [{"gid":"1","title":"住宅租赁条例","article":"第十八条出租人收取押金的，应当在住宅租赁合同中约定押金的金额。","doc_no":"","timeliness":"现行有效","url":"https://pkulaw.com/chl/x.html"}]
                """;
        List<DocumentPanelItem> items = svc.parseStatutes(raw);
        assertEquals(1, items.size());
        assertEquals("住宅租赁条例", items.get(0).getName());
        assertEquals("第十八条", items.get(0).getArticleNo());
        assertTrue(items.get(0).getContent().contains("押金"));
        assertEquals("现行有效", items.get(0).getTimeliness());
        assertEquals("https://pkulaw.com/chl/x.html", items.get(0).getUrl());
    }

    @Test
    void exactArticleNumberUsesChineseForm() {
        assertEquals("第二十九条", PkuLawStatuteSearchService.toExactArticleNumber("29"));
        assertEquals("第二十九条", PkuLawStatuteSearchService.toExactArticleNumber("第29条"));
        assertEquals("第六百七十六条", PkuLawStatuteSearchService.toExactArticleNumber("676"));
    }

    @Test
    void exactContentToolOnlyAcceptsSafeIntegerMainArticle() {
        assertEquals(23, PkuLawStatuteSearchService.toExactArticleNumberInt("第23条"));
        assertEquals(23, PkuLawStatuteSearchService.toExactArticleNumberInt("23.0"));
        assertEquals(null, PkuLawStatuteSearchService.toExactArticleNumberInt("第23条之二"));
        assertEquals(null, PkuLawStatuteSearchService.toExactArticleNumberInt("第二十三条"));
    }

    @Test
    void parsesKeywordLawList() {
        PkuLawProperties props = new PkuLawProperties();
        PkuLawStatuteSearchService svc = new PkuLawStatuteSearchService(props, null, new ObjectMapper(), new PkuLawQueryCache());
        String raw = """
                {"Message":"成功","Data":[{"Title":"商品房屋租赁管理办法","DocumentNO":"住建部令第6号","TimelinessDic":["现行有效"]}]}
                """;
        List<DocumentPanelItem> items = svc.parseStatutes(raw);
        assertEquals(1, items.size());
        assertEquals("商品房屋租赁管理办法", items.get(0).getName());
        assertTrue(items.get(0).getContent().contains("住建部令第6号"));
    }
}
