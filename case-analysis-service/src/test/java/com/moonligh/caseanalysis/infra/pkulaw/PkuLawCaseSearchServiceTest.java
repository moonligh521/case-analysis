package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class PkuLawCaseSearchServiceTest {

    @Test
    void parsesWrappedCaseList() {
        PkuLawProperties props = new PkuLawProperties();
        PkuLawCaseSearchService svc = new PkuLawCaseSearchService(props, null, new ObjectMapper(), null, new PkuLawQueryCache());
        String raw = """
                {"data":{"cases":[
                  {"title":"某某房屋租赁合同纠纷案","caseNo":"（2023）京01民终123号","summary":"押金应予返还"},
                  {"caseName":"竞业限制违约纠纷","ah":"（2022）沪0115民初456号","裁判要旨":"违约金酌减"}
                ]}}
                """;
        List<DocumentPanelItem> items = svc.parseCases(raw);
        assertEquals(2, items.size());
        assertEquals("某某房屋租赁合同纠纷案", items.get(0).getTitle());
        assertEquals("（2023）京01民终123号", items.get(0).getCaseNo());
        assertFalse(items.get(1).getTitle().isBlank());
    }

    @Test
    void parsesKeywordDetailFields() {
        PkuLawProperties props = new PkuLawProperties();
        PkuLawCaseSearchService svc = new PkuLawCaseSearchService(props, null, new ObjectMapper(), null, new PkuLawQueryCache());
        String raw = """
                {"Message":"成功","Data":[{
                  "Title":"严某;胡某买卖合同纠纷一审民事判决书",
                  "Court":"贵州省湄潭县人民法院",
                  "CaseFlag":"(2025)黔0328民初84号",
                  "LastInstanceDate":"2025.01.25",
                  "DocumentAttr":["判决书"],
                  "Identified":"本院认为，买卖合同合法有效。",
                  "RefereeResult":"一、被告支付购车款；二、驳回其余诉讼请求。",
                  "Url":"[北大法宝](https://www.pkulaw.com/pfnl/demo.html?way=mcp)"
                }]}
                """;
        List<DocumentPanelItem> items = svc.parseCases(raw);
        assertEquals(1, items.size());
        DocumentPanelItem c = items.get(0);
        assertEquals("严某;胡某买卖合同纠纷一审民事判决书", c.getTitle());
        assertEquals("(2025)黔0328民初84号", c.getCaseNo());
        assertEquals("贵州省湄潭县人民法院", c.getCourt());
        assertEquals("2025.01.25", c.getDecisionDate());
        assertEquals("判决", c.getDocType());
        assertTrue(c.getCourtOpinion().contains("本院认为"));
        assertTrue(c.getJudgmentResult().contains("被告支付"));
        assertEquals("https://www.pkulaw.com/pfnl/demo.html?way=mcp", c.getUrl());
    }

    @Test
    void infersLitigantsAndOverviewFromTitleAndAscertain() {
        PkuLawProperties props = new PkuLawProperties();
        PkuLawCaseSearchService svc = new PkuLawCaseSearchService(props, null, new ObjectMapper(), null, new PkuLawQueryCache());
        String raw = """
                {"Message":"成功","Data":[{
                  "Title":"上某与山西四建集团有限公司买卖合同纠纷一审民事判决书",
                  "Court":"山西省太原市小店区人民法院",
                  "CaseFlag":"(2020)晋0105民初5010号",
                  "TrialAfter":"原告上某与被告山西四建集团有限公司买卖合同纠纷一案，本院于2020年7月16日受理。",
                  "Ascertain":"本院查明：原、被告于2018年签订买卖合同。",
                  "Identified":"本院认为，质保期于",
                  "AgentDic":["黄某#山西大士律师事务所"],
                  "Url":"https://www.pkulaw.com/pfnl/demo.html?way=mcp"
                }]}
                """;
        List<DocumentPanelItem> items = svc.parseCases(raw);
        assertEquals(1, items.size());
        DocumentPanelItem c = items.get(0);
        assertEquals("本院查明：原、被告于2018年签订买卖合同。", c.getCaseOverview());
        assertEquals("https://www.pkulaw.com/pfnl/demo.html?way=mcp", c.getUrl());
        assertEquals(3, c.getParties().size());
        assertTrue(c.getParties().stream().anyMatch(p ->
                "上某".equals(p.getName()) && p.getRole() != null && p.getRole() == CaseParty.ROLE_PLAINTIFF));
        assertTrue(c.getParties().stream().anyMatch(p ->
                "山西四建集团有限公司".equals(p.getName()) && p.getRole() != null && p.getRole() == CaseParty.ROLE_DEFENDANT));
        assertTrue(c.getParties().stream().anyMatch(p ->
                "黄某".equals(p.getName()) && p.getRole() != null && p.getRole() == CaseParty.ROLE_AGENT));
    }
}
