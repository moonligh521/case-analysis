package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import com.moonligh.caseanalysis.infra.docparse.PageElement;
import com.moonligh.caseanalysis.infra.docparse.PageLayoutKind;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 合同纠纷2 OCR 基线（Result16 四份上传件 + 案情介绍原文）。
 * 不调用 P02 / 付款计划 / 组案。
 */
public final class ContractDispute2OcrBaselineFixture {

    static final String CONTRACT_ID = "67b20ce1f635451ca1a7d797e7ca5acf";
    static final String COLLECTION_ID = "f45c71861d2a4b1499b7be11d248af42";
    static final String JIUQUAN_ID = "545fbe96cc334e3aab4913ddbcce841b";
    static final String ACCEPTANCE_ID = "99daed0e14aa4321be20fce2e463bc02";
    static final String INTRO_ID = "case-intro-01";

    static final double CONTRACT_CONFIDENCE = 0.92;
    static final double COLLECTION_CONFIDENCE = 0.88;
    static final double JIUQUAN_CONFIDENCE = 0.90;
    static final double ACCEPTANCE_CONFIDENCE = 0.91;

    static final String CONTRACT_P1 = """
            科普展品采购项目
            采购合同书
            甲 方：合肥 有限公司
            乙 方：苏州 有限公司
            签订地点：北京
            签订日期：2022 年 7 月 11 日
            """;

    static final String CONTRACT_P3 = """
            2. 本合同中所有设备合计总金额：¥1,302,803.00，税率为 13% 增值税专用发票；技术服务费合计金额：¥150,000.00，税率为 6% 专用增值税专用发票。
            3. 费用支付 -
            - 3.1、本合同签订后，甲方在收到项目方支付的中标合同总价款的
            - 30%时，乙方向甲方开具相应金额的增值税专用发票后在7个工作日内，甲方向乙方支付合同总价款30%，计人民币(大写)：肆拾叁万伍仟捌佰肆拾元玖角整（小写：¥435,840.90元）；
            3.2乙方收到上述款项后开始备货及交货、安装。合同中所有货物到现场完成签收且初验（初验是指货物完整无损，配件齐全）后，乙方向甲方开具相应金额的增值税专用发票后在7个工作日内，甲方向乙方支付本合同总价款的30%，计人民币(大写)：肆拾叁万伍仟捌佰肆拾元玖角整（小写：¥435,840.90元）；
            3.3合同项下全部货物交付、安装调试完成并验收合格后，甲方在收到项目方支付的中标合同总价款的97%后，乙方向甲方开具相应金额的增值税专用发票后，7个工作日内，甲方向乙方支付本合同总价款的37%，计人民币(大写)：伍拾叁万柒仟伍佰叁拾柒元壹角壹分整（小写：¥537,537.11元），并向乙方出具终验报告；
            3.4本合同剩余3%的货款作为质量保证金，质保期十二个月（自竣工验收合格之日算起），质保期内无非人为因素且无法解决的质量问题的，甲方根据乙方开具的相应金额的增值税专用发票一次性无息付清，计：肆万叁仟伍佰捌拾肆元玖分整（小写：¥43,584.09元）。
            """;

    static final String COLLECTION_P1 = """
            催款项目信息表
            苏州某限公司 崔琳 合肥某公司
            合同总金额 1,452,803.00 对方逾期未支付总金额 1,016,962.10
            欠款原因 政府财政没有拨款给总包方
            """;

    static final String JIUQUAN_P1 = """
            酒泉市……建设工程项目验收表
            验收时间 2022年9月24日
            竣工验收结论
            """;

    static final String JIUQUAN_P2 = """
            竣工验收结论
            合格
            """;

    static final String ACCEPTANCE_P1 = """
            到货验收单
            验收单位：合肥 有限公司
            供货单位：苏州 限公司
            收货地址：酒泉市肃州区阳关路与正大路交叉路口往南约120米（酒泉市第七中学校内）
            1 高清弧形透明拼接屏 21 平方 合格
            """;

    static final String INTRO_P1 = """
            代理苏州某公司
            2022年7月11日，我方与合肥某公司签订《科普展品采购项目采购合同书》，约定：我方向对方提供科普设施设备及相关设施设备安装、调试、设备使用培训及售后服务事宜，对方分四期向原告支付合同款项共计1,452,803元，质保期为竣工验收合格之日后12个月。2022年8月29日，双方确认货物到货验收完成。2023年8月29日，合同约定的质保期结束。对方尚欠款项1,016,962.1元。原因：项目方未支付。
            """;

    private ContractDispute2OcrBaselineFixture() {}

    public static RecognitionResult contract() {
        Map<Integer, String> texts = Map.of(1, CONTRACT_P1, 3, CONTRACT_P3, 36, "项目共计\n¥1,452,803.00");
        return file(
                "采购合同.pdf",
                "c48abc5a9dc58cd9554b826bb",
                RecognizeJobStatus.SUCCESS,
                36,
                36,
                pages(36, CONTRACT_CONFIDENCE, texts, Map.of()),
                List.of(),
                false);
    }

    public static RecognitionResult collectionSheet() {
        RecognizedPage page = page(1, COLLECTION_CONFIDENCE, COLLECTION_P1, PageLayoutKind.TABLE, List.of(
                OcrTextBlock.builder()
                        .blockId("t1")
                        .pageNo(1)
                        .type("TABLE")
                        .rawText(COLLECTION_P1)
                        .recognitionConfidence(COLLECTION_CONFIDENCE)
                        .readingOrder(1)
                        .build()));
        PageElement table = PageElement.builder()
                .elementId("e1")
                .pageNo(1)
                .kind(PageLayoutKind.TABLE)
                .tableMarkdown("|合同总金额|对方逾期未支付总金额|\n|1,452,803.00|1,016,962.10|")
                .confidence(COLLECTION_CONFIDENCE)
                .build();
        return file(
                "催款项目信息表（合肥某公司）苏州创科.xlsx",
                "d2b71fe8f7",
                RecognizeJobStatus.SUCCESS,
                1,
                1,
                List.of(page),
                List.of(table),
                false);
    }

    public static RecognitionResult jiuquanAcceptance() {
        return file(
                "酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf",
                "04981989",
                RecognizeJobStatus.SUCCESS,
                2,
                2,
                List.of(
                        page(1, JIUQUAN_CONFIDENCE, JIUQUAN_P1, PageLayoutKind.FORM_RECEIPT, List.of()),
                        page(2, JIUQUAN_CONFIDENCE, JIUQUAN_P2, PageLayoutKind.FORM_RECEIPT, List.of())),
                List.of(),
                true);
    }

    public static RecognitionResult arrivalAcceptance() {
        Map<Integer, String> texts = Map.of(1, ACCEPTANCE_P1);
        RecognizedPage first = page(
                1,
                ACCEPTANCE_CONFIDENCE,
                ACCEPTANCE_P1,
                PageLayoutKind.TABLE,
                List.of(OcrTextBlock.builder()
                        .blockId("a1")
                        .pageNo(1)
                        .type("TABLE")
                        .rawText(ACCEPTANCE_P1)
                        .recognitionConfidence(ACCEPTANCE_CONFIDENCE)
                        .build()));
        List<RecognizedPage> pages = new ArrayList<>();
        pages.add(first);
        for (int n = 2; n <= 25; n++) {
            pages.add(page(n, ACCEPTANCE_CONFIDENCE, texts.getOrDefault(n, ""), PageLayoutKind.TABLE, List.of()));
        }
        return file(
                "验收单.pdf",
                "c859530e0b99c7cdfef0123a95",
                RecognizeJobStatus.SUCCESS,
                25,
                25,
                pages,
                List.of(PageElement.builder()
                        .elementId("acc-table")
                        .pageNo(1)
                        .kind(PageLayoutKind.TABLE)
                        .tableMarkdown("|序号|产品名称|数量|验收是否合格|\n|1|高清弧形透明拼接屏|21 平方|合格|")
                        .confidence(ACCEPTANCE_CONFIDENCE)
                        .build()),
                true);
    }

    public static RecognitionResult caseIntro() {
        return file(
                "01案情介绍.txt",
                "case-intro-v1",
                RecognizeJobStatus.SUCCESS,
                1,
                1,
                List.of(page(1, 1.0, INTRO_P1, PageLayoutKind.PLAIN_TEXT, List.of())),
                List.of(),
                false);
    }

    private static RecognitionResult file(
            String fileName,
            String hash,
            RecognizeJobStatus status,
            int pageTotal,
            int pageSuccess,
            List<RecognizedPage> pages,
            List<PageElement> elements,
            boolean cacheHit) {
        return RecognitionResult.builder()
                .fileName(fileName)
                .contentHash(hash)
                .status(status)
                .pageTotal(pageTotal)
                .pageSuccess(pageSuccess)
                .pages(pages)
                .elements(elements)
                .sourceFormat(fileName.endsWith(".xlsx") ? "XLSX" : fileName.endsWith(".txt") ? "TXT" : "PDF")
                .ocrElapsedMs(12L)
                .ocrCacheHit(cacheHit)
                .build();
    }

    private static List<RecognizedPage> pages(
            int total, double confidence, Map<Integer, String> texts, Map<Integer, PageLayoutKind> layouts) {
        List<RecognizedPage> pages = new ArrayList<>(total);
        for (int n = 1; n <= total; n++) {
            pages.add(page(
                    n,
                    confidence,
                    texts.getOrDefault(n, ""),
                    layouts.getOrDefault(n, PageLayoutKind.PLAIN_TEXT),
                    List.of()));
        }
        return pages;
    }

    private static RecognizedPage page(
            int pageNo,
            double confidence,
            String text,
            PageLayoutKind layout,
            List<OcrTextBlock> blocks) {
        return RecognizedPage.builder()
                .pageNo(pageNo)
                .status(PageRecognizeStatus.SUCCESS)
                .ocrText(text)
                .ocrConfidence(confidence)
                .layoutKind(layout)
                .blocks(blocks)
                .build();
    }
}
