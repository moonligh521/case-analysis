package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatuteClaimAwareRankerTest {

    private final StatuteClaimAwareRanker ranker = new StatuteClaimAwareRanker();

    @Test
    void prefersOverdueInterestArticleAndDropsRolloverConflict() {
        DocumentPanelItem art28 = DocumentPanelItem.statute(
                "民间借贷规定", "第二十八条",
                "借贷双方对前期借款本息结算后将利息计入后期借款本金并重新出具债权凭证",
                null);
        art28.setScore(0.99);
        DocumentPanelItem art29 = DocumentPanelItem.statute(
                "民间借贷规定", "第二十九条",
                "既未约定借期内利率，也未约定逾期利率，出借人主张借款人自逾期还款之日起承担逾期还款违约责任的，人民法院应予支持",
                null);
        art29.setScore(0.50);
        DocumentPanelItem art675 = DocumentPanelItem.statute(
                "民法典", "第六百七十五条",
                "借款人应当按照约定的期限返还借款",
                null);
        art675.setScore(0.40);

        String claim = "民间借贷 逾期未还 主张逾期利息 未约定借期内利率 贷款市场报价利率 偿还本金";
        List<DocumentPanelItem> out = ranker.rerank(claim, List.of(art28, art29, art675));

        assertEquals(2, out.size());
        assertEquals("第二十九条", out.get(0).getArticleNo());
        assertTrue(out.stream().noneMatch(i -> "第二十八条".equals(i.getArticleNo())));
        assertTrue(out.stream().anyMatch(i -> "第六百七十五条".equals(i.getArticleNo())));
    }

    @Test
    void returnsEmptyRatherThanOnlyConflictingHit() {
        DocumentPanelItem art28 = DocumentPanelItem.statute(
                "民间借贷规定", "第二十八条",
                "利息计入后期借款本金并重新出具债权凭证",
                null);
        String claim = "主张逾期利息 未约定逾期利率 LPR";
        List<DocumentPanelItem> out = ranker.rerank(claim, List.of(art28));
        assertTrue(out.isEmpty());
    }

    @Test
    void rankBeforeLimitKeepsSupportingArticleBuriedAtTail() {
        List<DocumentPanelItem> merged = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            DocumentPanelItem noise = DocumentPanelItem.statute(
                    "民间借贷规定", "第二十八条",
                    "借贷双方对前期借款本息结算后将利息计入后期借款本金并重新出具债权凭证",
                    null);
            noise.setScore(0.9 - i * 0.01);
            noise.setChunkId((long) i);
            merged.add(noise);
        }
        DocumentPanelItem art29 = DocumentPanelItem.statute(
                "民间借贷规定", "第二十九条",
                "既未约定借期内利率，也未约定逾期利率，出借人主张借款人自逾期还款之日起承担逾期还款违约责任的，人民法院应予支持",
                null);
        art29.setScore(0.2);
        art29.setChunkId(99L);
        merged.add(art29);

        String claim = "逾期利息 未约定利率 LPR 偿还本金";
        // 模拟错误顺序：先截断再重排 → 好条文被丢掉
        List<DocumentPanelItem> truncatedFirst = new java.util.ArrayList<>(merged.subList(0, 5));
        assertTrue(ranker.rerank(claim, truncatedFirst).isEmpty());

        // 正确顺序：先重排再截断 → 保留支撑条文
        List<DocumentPanelItem> ranked = ranker.rerank(claim, merged);
        List<DocumentPanelItem> limited = ranked.size() <= 5 ? ranked : ranked.subList(0, 5);
        assertEquals(1, limited.size());
        assertEquals("第二十九条", limited.get(0).getArticleNo());
    }

    @Test
    void limitPreservesAllSupportingEvenBeyondCap() {
        DocumentPanelItem art9 = DocumentPanelItem.statute(
                "民间借贷规定", "第九条",
                "以银行转账形式支付的，自资金到达借款人账户时可以视为合同成立", null);
        art9.setScore(0.5);
        DocumentPanelItem art29 = DocumentPanelItem.statute(
                "民间借贷规定", "第二十九条",
                "既未约定借期内利率，也未约定逾期利率，出借人主张借款人自逾期还款之日起承担逾期还款违约责任的，人民法院应予支持",
                null);
        art29.setScore(0.5);
        DocumentPanelItem art675 = DocumentPanelItem.statute(
                "民法典", "第六百七十五条", "借款人应当按照约定的期限返还借款", null);
        art675.setScore(0.4);
        DocumentPanelItem art676 = DocumentPanelItem.statute(
                "民法典", "第六百七十六条",
                "借款人未按照约定的期限返还借款的，应当支付逾期利息", null);
        art676.setScore(0.4);
        DocumentPanelItem noise = DocumentPanelItem.statute(
                "民法典", "第六百七十四条", "借款人应当按照约定的期限支付利息", null);
        noise.setScore(0.9);

        String claim = "银行转账 合同成立 偿还本金 逾期利息 未约定利率 LPR";
        List<DocumentPanelItem> ranked = ranker.rerank(
                claim, List.of(noise, art9, art29, art675, art676));
        List<DocumentPanelItem> limited = ranker.limitPreservingSupporting(claim, ranked, 2);

        assertEquals(4, limited.size());
        assertTrue(limited.stream().anyMatch(i -> "第九条".equals(i.getArticleNo())));
        assertTrue(limited.stream().anyMatch(i -> "第二十九条".equals(i.getArticleNo())));
        assertTrue(limited.stream().anyMatch(i -> "第六百七十五条".equals(i.getArticleNo())));
        assertTrue(limited.stream().anyMatch(i -> "第六百七十六条".equals(i.getArticleNo())));
        assertTrue(limited.stream().noneMatch(i -> "第六百七十四条".equals(i.getArticleNo())));
    }
}
