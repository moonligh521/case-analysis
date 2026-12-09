package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AcceptanceFactExtractorTest {

    private final AcceptanceFactExtractor extractor = new AcceptanceFactExtractor();

    @Test
    void projectAcceptanceTableWithRectificationListProducesRisk() {
        String text = """
                酒泉市建设工程项目验收表
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                2、安装、使用、操作培训未进行
                3、部分设备在使用过程中根据情况进一步优化。
                """;
        AcceptanceFactExtractor.Extraction out = extractor.extract(text);
        assertTrue(out.acceptanceContext());
        assertFalse(out.rectificationItems().isEmpty());
        assertTrue(out.rectificationItems().stream().anyMatch(i -> i.contains("资料缺失")));
    }

    @Test
    void splitsChineseNumberedCircleAndNewlineLists() {
        String text = """
                项目验收表
                整改事项：
                1、部分设备资料缺失
                2、隔离线高度不够
                （一）培训未进行
                ①部分设备需进一步优化
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertTrue(items.size() >= 3);
        assertTrue(items.stream().anyMatch(i -> i.contains("资料缺失")));
        assertTrue(items.stream().anyMatch(i -> i.contains("隔离线")));
        assertTrue(items.stream().anyMatch(i -> i.contains("培训") || i.contains("进一步优化")));
    }

    @Test
    void acceptanceTableTitleAloneDoesNotProduceRisk() {
        AcceptanceFactExtractor.Extraction out = extractor.extract("酒泉市建设工程项目验收表");
        assertTrue(out.acceptanceContext());
        assertTrue(out.rectificationItems().isEmpty());
    }

    @Test
    void rectificationWithoutAcceptanceContextDoesNotMarkAcceptance() {
        AcceptanceFactExtractor.Extraction out = extractor.extract("请尽快整改付款流程中的资料缺失问题");
        assertFalse(out.acceptanceContext());
        assertTrue(out.rectificationItems().isEmpty());
    }

    @Test
    void riskQuoteContainsMissingDocsTrainingAndOptimization() {
        String text = """
                验收单
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                2、安装、使用、操作培训未进行
                3、部分设备在使用过程中根据情况进一步优化。
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertTrue(items.stream().anyMatch(i -> i.contains("资料缺失")));
        assertTrue(items.stream().anyMatch(i -> i.contains("培训未进行")));
        assertTrue(items.stream().anyMatch(i -> i.contains("进一步优化")));
    }

    @Test
    void numberedRectificationItemsKeepNumbersAndParenthesesOutOfContent() {
        String text = """
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                2、隔离线高度不够（1.6）
                3、安装、使用、操作培训未进行（段晓）
                4、部分设备在使用过程中根据情况进一步优化。
                工程增（减）减情况
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertEquals(
                List.of(
                        "部分设备资料缺失",
                        "隔离线高度不够（1.6）",
                        "安装、使用、操作培训未进行（段晓）",
                        "部分设备在使用过程中根据情况进一步优化"),
                items);
    }

    @Test
    void rectificationHeaderIsNotAnItem() {
        String text = """
                验收表
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertFalse(items.stream().anyMatch(i -> i.contains("需要进一步整改的内容及项目")));
    }

    @Test
    void sectionBoundaryStopsBeforeEngineeringIncreaseDecrease() {
        String text = """
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                2、隔离线高度不够（1.6）
                工程增（减）减情况
                增加金额1000元
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertEquals(List.of("部分设备资料缺失", "隔离线高度不够（1.6）"), items);
    }

    @Test
    void sameInputProducesStableNormalizedKey() {
        String text = """
                验收表
                需要进一步整改的内容及项目
                1、部分设备资料缺失
                """;
        String quoteA = "整改事项：" + String.join("；", extractor.extractRectificationItems(text));
        String quoteB = "整改事项：" + String.join("；", extractor.extractRectificationItems(text));
        assertEquals(
                AcceptanceFactExtractor.normalizeQuote(quoteA),
                AcceptanceFactExtractor.normalizeQuote(quoteB));
    }

    @Test
    void splitsInlineSequentialArabicNumbering() {
        String text = """
                需要进一步整改的内容及项目
                1、部分设备资料缺失 2、隔离线高度不够（1.6） 3、安装、使用、操作培训未进行（段晓） 4、部分设备在使用过程中根据情况进一步优化。
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertEquals(
                List.of(
                        "部分设备资料缺失",
                        "隔离线高度不够（1.6）",
                        "安装、使用、操作培训未进行（段晓）",
                        "部分设备在使用过程中根据情况进一步优化"),
                items);
    }

    @Test
    void doesNotSplitDecimalDimensionAsListNumber() {
        String text = """
                需要进一步整改的内容及项目
                1、隔离线高度不够（1.6）
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertEquals(List.of("隔离线高度不够（1.6）"), items);
    }

    @Test
    void preservesParenthesizedDimension() {
        String text = """
                需要进一步整改的内容及项目
                1、隔离线高度不够（1.6） 2、资料缺失
                """;
        List<String> items = extractor.extractRectificationItems(text);
        assertTrue(items.stream().anyMatch(i -> i.contains("1.6")));
        assertTrue(items.stream().anyMatch(i -> i.contains("资料缺失")));
    }

    @Test
    void removesOnlyIsolatedTrailingListNumber() throws Exception {
        var method = AcceptanceFactExtractor.class.getDeclaredMethod("cleanItem", String.class);
        method.setAccessible(true);
        assertEquals("部分设备资料缺失", method.invoke(extractor, "部分设备资料缺失 2、"));
    }
}
