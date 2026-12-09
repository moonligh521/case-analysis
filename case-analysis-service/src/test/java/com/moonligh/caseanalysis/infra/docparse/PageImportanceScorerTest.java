package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PageImportanceScorerTest {

    @Test
    void contractDispute2CriticalTokensScoredForBatchSelection() {
        String contractText = """
                合同总价1,452,803元，分四期支付。2022年8月29日到货验收完成，质保期12个月。
                尚欠1,016,962.1元，项目方未支付。
                """;
        java.util.Set<String> tokens = PageImportanceScorer.extractCriticalTokens(contractText);
        assertTrue(tokens.stream().anyMatch(t -> t.contains("452,803") || t.contains("452803")), tokens.toString());
        assertTrue(PageImportanceScorer.scoreText(contractText, 8) > PageImportanceScorer.scoreText("空白页", 8));
    }

    @Test
    void moneyAndContractScoreHigh() {
        RecognizedPage p = RecognizedPage.builder()
                .pageNo(1)
                .route(PageRoute.HYBRID)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("分销合作协议 合作费用60000元 签订日期2024年9月13日 甲方 乙方")
                .build();
        int score = PageImportanceScorer.score(p, 100, 8);
        assertTrue(score >= 40, "score=" + score);
        assertEquals(PageImportanceScorer.Tier.L1, PageImportanceScorer.tier(score, 40, 20));
    }

    @Test
    void contractCoverWithoutMoneyStillL1() {
        RecognizedPage p = RecognizedPage.builder()
                .pageNo(1)
                .route(PageRoute.HYBRID)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("合同编号: 分销合作协议 甲方: 某某科普服务有限公司 乙方: 张三 签订日期: 2024 年 9 月 13 日")
                .build();
        int score = PageImportanceScorer.score(p, 105, 8);
        assertTrue(score >= 40, "score=" + score);
    }

    @Test
    void exitClausePageScoresHigh() {
        RecognizedPage p = RecognizedPage.builder()
                .pageNo(4)
                .route(PageRoute.HYBRID)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("第四条 原告自愿退出需提前30天以书面形式提出，经书面同意后方可解除本合同约定的合作关系。不予返还合作费用。")
                .build();
        int score = PageImportanceScorer.score(p, 105, 8);
        assertTrue(score >= 40, "score=" + score);
    }

    @Test
    void meituanReceiptLowerThanContract() {
        RecognizedPage receipt = RecognizedPage.builder()
                .pageNo(14)
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .layoutKind(PageLayoutKind.FORM_RECEIPT)
                .mergedText("收据 No.1066738 开票日期:2024-03-17 收款方名称:美团外卖 收款金额:100.00元")
                .build();
        RecognizedPage contract = RecognizedPage.builder()
                .pageNo(1)
                .route(PageRoute.HYBRID)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("分销合作协议 甲方 乙方 鉴于：本合同自签订之日起生效")
                .build();
        int r = PageImportanceScorer.score(receipt, 105, 8);
        int c = PageImportanceScorer.score(contract, 105, 8);
        assertTrue(c > r, "contract=" + c + " receipt=" + r);
    }

    @Test
    void marketingWithoutMoneyLower() {
        RecognizedPage p = RecognizedPage.builder()
                .pageNo(30)
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("销量暴涨名利双收招商会科学队长运营介绍很多话凑字数一二三四五六七八九十")
                .build();
        int score = PageImportanceScorer.score(p, 100, 8);
        assertTrue(score < 40);
    }

    @Test
    void chatUiWithoutContractDemoted() {
        RecognizedPage p = RecognizedPage.builder()
                .pageNo(20)
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .layoutKind(PageLayoutKind.CHAT_SCREENSHOT)
                .mergedText("09:52 4G+ 69% 早安今天过得怎么样 morning jog through the city park homemade breakfast 很多闲聊文字凑字数")
                .build();
        int score = PageImportanceScorer.score(p, 105, 8);
        assertTrue(score < 30, "score=" + score);
    }
}

class PriorityDigestBuilderTest {

    @Test
    void priorityPutsMoneyPageBeforeFillingOnlyHead() {
        OcrProperties props = new OcrProperties();
        props.setDigestPriorityEnabled(true);
        props.setDigestMaxChars(900);
        props.setDigestL1SummaryChars(120);
        props.setDigestL2SummaryChars(80);
        props.setDigestL3LineMaxChars(40);
        props.setDigestHighScoreThreshold(40);
        props.setDigestMidScoreThreshold(20);
        props.setUnreadableMinChars(8);
        props.setDigestOverlapEnabled(false);

        List<RecognizedPage> pages = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            pages.add(RecognizedPage.builder()
                    .pageNo(i)
                    .route(PageRoute.IMAGE)
                    .status(PageRecognizeStatus.SUCCESS)
                    .mergedText("普通说明文字没有关键字段凑字数" + i + "一二三四五六七八九十")
                    .build());
        }
        pages.add(RecognizedPage.builder()
                .pageNo(80)
                .route(PageRoute.HYBRID)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("合同费用60000元 日期2024年9月13日 甲方签字盖章 本协议自愿退出需提前30天")
                .build());

        var out = PriorityDigestBuilder.build(pages, List.of(), 105, false, props);
        assertEquals("PRIORITY_V4", out.strategy());
        assertTrue(out.text().contains("60000") || out.text().contains("第80页"));
        assertTrue(out.text().contains("【摘要策略】"));
    }

    @Test
    void sameTierEmittedInPageOrderNotScoreOrder() {
        OcrProperties props = new OcrProperties();
        props.setDigestPriorityEnabled(true);
        props.setDigestMaxChars(700);
        props.setDigestL1SummaryChars(200);
        props.setDigestL2SummaryChars(60);
        props.setDigestL3LineMaxChars(30);
        props.setDigestHighScoreThreshold(40);
        props.setDigestMidScoreThreshold(20);
        props.setUnreadableMinChars(8);
        props.setDigestOverlapEnabled(false);

        // 两页都易进 L1：收据页号更小，V4 要求页序优于分数序
        List<RecognizedPage> pages = List.of(
                RecognizedPage.builder()
                        .pageNo(14)
                        .route(PageRoute.IMAGE)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.FORM_RECEIPT)
                        .mergedText("收据 美团外卖 收款金额:100.00元 开票日期:2024年3月17日 很多小票字段凑字数一二三四")
                        .build(),
                RecognizedPage.builder()
                        .pageNo(50)
                        .route(PageRoute.HYBRID)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("分销合作协议 甲方 乙方 鉴于：自愿退出需提前30天书面提出 本合同权利与义务 60000元")
                        .build());

        var out = PriorityDigestBuilder.build(pages, List.of(), 105, false, props);
        assertEquals("PRIORITY_V4", out.strategy());
        int p14 = out.text().indexOf("【第14页");
        int p50 = out.text().indexOf("【第50页");
        assertTrue(p14 >= 0 && p50 >= 0 && p14 < p50, () -> out.text());
        assertTrue(out.text().contains("自愿退出"), () -> out.text());
    }

    @Test
    void overlapInsertsPreviousPageTail() {
        OcrProperties props = new OcrProperties();
        props.setDigestPriorityEnabled(false);
        props.setDigestOverlapEnabled(true);
        props.setDigestPageOverlapChars(8);
        props.setDigestMaxChars(12000);
        props.setPageSummaryMaxChars(200);
        props.setUnreadableMinChars(8);

        List<RecognizedPage> pages = List.of(
                RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("AAAAAAAA尾部衔接")
                        .build(),
                RecognizedPage.builder()
                        .pageNo(2)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("续上页内容BBBBBBBB")
                        .build());

        var out = PriorityDigestBuilder.build(pages, List.of(), 2, false, props);
        assertTrue(out.text().contains("【跨页衔接·上页末】"), () -> out.text());
        assertTrue(out.text().contains("尾部衔接"), () -> out.text());
    }

    @Test
    void mixedKindMapsToMixedStrategy() {
        assertEquals(
                com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy.MIXED,
                PageLayoutAnalyzer.toPromptStrategy(PageLayoutKind.MIXED));
    }
}
