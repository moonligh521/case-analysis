package com.moonligh.caseanalysis.infra.ocr;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DashScopeVisionOcrClientSourceHygieneTest {

    @Test
    void noLongChinesePromptRulesInOcrSource() throws Exception {
        Path ocr = Path.of("src/main/java/com/moonligh/caseanalysis/infra/ocr/DashScopeVisionOcrClient.java");
        if (!Files.exists(ocr)) {
            ocr = Path.of("law-legal-ai-common/law-legal-ai-common-ocr/src/main/java/com/moonligh/caseanalysis/infra/ocr/DashScopeVisionOcrClient.java");
        }
        String content = Files.readString(ocr, StandardCharsets.UTF_8);
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("//")
                    || trimmed.startsWith("*")
                    || trimmed.startsWith("/*")
                    || trimmed.contains("log.")) {
                continue;
            }
            if (line.matches(".*[\\u4e00-\\u9fff]{20,}.*")
                    && (line.contains("禁止") || line.contains("你是") || line.contains("必须") || line.contains("整理助手"))) {
                throw new AssertionError("疑似硬编码业务规则: " + ocr.getFileName() + " → " + trimmed);
            }
        }
    }
}
