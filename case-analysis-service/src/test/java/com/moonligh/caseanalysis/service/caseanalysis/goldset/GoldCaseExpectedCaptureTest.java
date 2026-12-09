package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Captures production expected snapshots for contract-dispute-2/3 and writes case.json resources. */
class GoldCaseExpectedCaptureTest {
    private final ObjectMapper mapper = new ObjectMapper()
            .findAndRegisterModules()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS)
            .enable(SerializationFeature.INDENT_OUTPUT);

    @Test
    void capturesAndWritesContractDisputeTwoAndThree() throws Exception {
        CaseAnalysisGoldCase case2 = GoldCaseExpectedCapture.capture(
                skeletonCase2(), List.of("PAYMENT_DUE_CERTAIN"));
        CaseAnalysisGoldCase case3 = GoldCaseExpectedCapture.capture(
                skeletonCase3(), List.of("SALE_PRICE"));

        new GoldCaseSchemaValidator(mapper).validate(case2);
        new GoldCaseSchemaValidator(mapper).validate(case3);

        if (Boolean.parseBoolean(System.getProperty("gold.capture.write", "false"))) {
            Path resources = Path.of("src/test/resources/goldset").toAbsolutePath().normalize();
            write(resources.resolve("contract-dispute-2/case.json"), case2);
            write(resources.resolve("contract-dispute-3/case.json"), case3);
            Files.writeString(resources.resolve("index.txt"), """
                    contract-dispute-2/case.json
                    contract-dispute-3/case.json
                    """);
            GoldCaseLoader loader = new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper));
            GoldSetRegistry fromDisk = GoldSetRegistry.fromPaths(loader, List.of(
                    resources.resolve("contract-dispute-2/case.json"),
                    resources.resolve("contract-dispute-3/case.json")));
            assertEquals(2, fromDisk.cases().size());
            assertTrue(new GoldSetRunner(new GoldThresholdPolicy()).run(fromDisk).passed());
        }

        GoldSetRegistry registry = new GoldSetRegistry(List.of(case2, case3));
        assertEquals(2, registry.cases().size());
        assertTrue(registry.cases().stream().anyMatch(row -> "contract-dispute-3".equals(row.caseId())));

        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy()).run(registry);
        assertTrue(report.passed(), () -> String.valueOf(report));
        assertEquals(2, report.validCaseCount());
        assertEquals("BUSINESS_RELEASE_NOT_MET", report.releaseCode());
    }

    private void write(Path path, CaseAnalysisGoldCase goldCase) throws Exception {
        Files.createDirectories(path.getParent());
        mapper.writeValue(path.toFile(), goldCase);
    }

    static CaseAnalysisGoldCase skeletonCase2() {
        return new CaseAnalysisGoldCase(
                "1.0",
                "contract-dispute-2",
                "CONTRACT",
                List.of("SALE"),
                new CaseAnalysisGoldCase.Input(
                        "苏州某公司与合肥某公司科普展品采购合同价款争议",
                        "合同关系、到货验收、质保期届满及欠付价款是否具备事实依据",
                        "原告",
                        "评估采购合同欠款请求并识别证据缺口",
                        List.of(
                                new CaseAnalysisGoldCase.ConfirmedMaterial(
                                        "contract-dispute-2-contract",
                                        "采购合同.pdf",
                                        List.of(new CaseAnalysisGoldCase.Page(
                                                1,
                                                "2022年7月11日，苏州某公司与合肥某公司签订《科普展品采购项目采购合同书》，"
                                                        + "约定：苏州某公司向对方提供科普设施设备及相关设施设备安装、调试、设备使用培训及售后服务事宜，"
                                                        + "对方分四期向原告支付合同款项共计1,452,803元，质保期为竣工验收合格之日后12个月。",
                                                "SUCCESS"))),
                                new CaseAnalysisGoldCase.ConfirmedMaterial(
                                        "contract-dispute-2-acceptance",
                                        "验收及欠款说明.pdf",
                                        List.of(new CaseAnalysisGoldCase.Page(
                                                1,
                                                "2022年8月29日，双方确认货物到货验收完成。2023年8月29日，合同约定的质保期结束。"
                                                        + "对方尚欠款项1,016,962.1元。原因：项目方未支付。",
                                                "SUCCESS"))))),
                new CaseAnalysisGoldCase.ExecutionFixture(
                        List.of(new CaseAnalysisGoldCase.AuthorityHit(
                                "H-CONTRACT-1",
                                "NORMATIVE",
                                "中华人民共和国民法典",
                                "第五百零九条",
                                "现行有效",
                                "当事人应当按照约定全面履行自己的义务，并应当遵循诚信原则，根据合同的性质、目的和交易习惯履行通知、协助、保密等义务。")),
                        List.of("DROP_CONCLUSION_AUTHORITY_TOPOLOGY")),
                null);
    }

    static CaseAnalysisGoldCase skeletonCase3() {
        return new CaseAnalysisGoldCase(
                "1.0",
                "contract-dispute-3",
                "CONTRACT",
                List.of(),
                new CaseAnalysisGoldCase.Input(
                        "侯某与刘某欠条借贷催收争议",
                        "借款关系、欠条约定清偿期限及未偿还事实是否具备依据",
                        "原告",
                        "评估借贷返还请求并识别证据缺口",
                        List.of(
                                new CaseAnalysisGoldCase.ConfirmedMaterial(
                                        "contract-dispute-3-iou",
                                        "欠条.pdf",
                                        List.of(new CaseAnalysisGoldCase.Page(
                                                1,
                                                "2023年12月26日至28日，被告刘某陆续向侯某借款共计130500元，"
                                                        + "并于2024年7月6日出具欠条一张，约定2024年8月8日前清偿全部欠款。",
                                                "SUCCESS"))),
                                new CaseAnalysisGoldCase.ConfirmedMaterial(
                                        "contract-dispute-3-demand",
                                        "催要说明.pdf",
                                        List.of(new CaseAnalysisGoldCase.Page(
                                                1,
                                                "到期后，侯某多次要求刘某清偿欠款，但刘某一直拖延推诿，至今仍未偿还欠款。",
                                                "SUCCESS"))))),
                new CaseAnalysisGoldCase.ExecutionFixture(
                        List.of(new CaseAnalysisGoldCase.AuthorityHit(
                                "H-CONTRACT-3",
                                "NORMATIVE",
                                "中华人民共和国民法典",
                                "第六百七十五条",
                                "现行有效",
                                "借款人应当按照约定的期限返还借款。对借款期限没有约定或者约定不明确，"
                                        + "依据本法第五百一十条的规定仍不能确定的，借款人可以随时返还；贷款人可以催告借款人在合理期限内返还。")),
                        List.of("DROP_CONCLUSION_AUTHORITY_TOPOLOGY")),
                null);
    }
}
