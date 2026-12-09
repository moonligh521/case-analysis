package com.moonligh.caseanalysis.infra.caprompt;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 合同纠纷样本关键字段经材料用户模版渲染后仍保留。
 */
class CaseAnalysisMaterialUserPromptRegressionTest {

    private static final Path CASE2_INTRO = Path.of(
            "docs/合同纠纷案例/合同纠纷2-代理原告/01案情介绍.txt");
    private static final Path CASE3_INTRO = Path.of(
            "docs/合同纠纷案例/合同纠纷3-代理原告/01案情介绍.txt");

    @Test
    void contractDispute2ConfirmedTextPreservesAmountsInUserTemplate() throws Exception {
        String intro = readCaseIntro(CASE2_INTRO);
        String confirmed = """
                2022年7月11日签订《科普展品采购项目采购合同书》，合同款项共计1,452,803元。
                2022年8月29日货物到货验收完成。2023年8月29日质保期结束。尚欠1,016,962.1元。
                """;
        CaseAnalysisPromptCatalog catalog = catalogWithFallback(Map.of(
                PromptFallbackCatalog.key("material", "MAT_ORGANIZE_USER"),
                "【已确认原文｜{{file_name}}】\n{{confirmed_text}}"));
        String user = catalog.materialUserPrompt(
                CaseAnalysisPromptNodes.MAT_ORGANIZE_USER,
                Map.of("file_name", "采购合同.pdf", "confirmed_text", confirmed));
        assertTrue(user.contains("1,452,803"), user);
        assertTrue(user.contains("1,016,962.1"), user);
        assertTrue(user.contains("到货验收"), user);
        assertTrue(intro.contains("1452803") || intro.contains("1,452,803"));
    }

    @Test
    void contractDispute3ConfirmedTextPreservesLoanFactsInUserTemplate() throws Exception {
        String intro = readCaseIntro(CASE3_INTRO);
        String confirmed = """
                2023年12月26日至28日刘某向侯某借款共计130500元，2024年7月6日出具欠条，
                约定2024年8月8日前清偿全部欠款。
                """;
        CaseAnalysisPromptCatalog catalog = catalogWithFallback(Map.of(
                PromptFallbackCatalog.key("material", "MAT_ORGANIZE_USER"),
                "【已确认原文｜{{file_name}}】\n{{confirmed_text}}"));
        String user = catalog.materialUserPrompt(
                CaseAnalysisPromptNodes.MAT_ORGANIZE_USER,
                Map.of("file_name", "欠条.pdf", "confirmed_text", confirmed));
        assertTrue(user.contains("130500"), user);
        assertTrue(user.contains("欠条"), user);
        assertTrue(user.contains("2024年8月8日"), user);
        assertTrue(intro.contains("130500"));
        assertTrue(intro.contains("欠条"));
    }

    private static String readCaseIntro(Path relative) throws Exception {
        Path fromModule = Path.of("").toAbsolutePath().resolve(relative);
        Path fromRepo = Path.of("..").toAbsolutePath().normalize().resolve(relative);
        Path p = Files.exists(fromModule) ? fromModule : fromRepo;
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static CaseAnalysisPromptCatalog catalogWithFallback(Map<String, String> fallback) {
        CaseAnalysisPromptProperties props = new CaseAnalysisPromptProperties();
        props.setEnabled(false);
        PromptFallbackCatalog table = new PromptFallbackCatalog(props);
        table.applySnapshot(fallback);
        return new CaseAnalysisPromptCatalog(props, new ObjectMapper(), table);
    }
}
