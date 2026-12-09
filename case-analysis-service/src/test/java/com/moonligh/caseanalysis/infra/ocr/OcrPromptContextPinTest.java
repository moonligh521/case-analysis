package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;
import com.moonligh.caseanalysis.infra.caprompt.MaterialPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OcrPromptContextPinTest {

    @Test
    void ocrBatchPinsSystemVersionAcrossPages() {
        MaterialPromptCatalog catalog = new PinCatalog();
        OcrPromptContext.run("验收单.pdf", 4, () -> {
            PromptSnapshot p1 = OcrPromptContext.snapshot(catalog, OcrPromptStrategy.TABLE, 1);
            PromptSnapshot p3 = OcrPromptContext.snapshot(catalog, OcrPromptStrategy.TABLE, 3);
            assertEquals("V2.1", p1.versionNo());
            assertEquals("V2.1", p3.versionNo());
            assertEquals("页1/4", p1.userPrompt());
            assertEquals("页3/4", p3.userPrompt());
            assertTrue(!p1.promptHash().equals(p3.promptHash()));
            return null;
        });
    }

    private static final class PinCatalog implements MaterialPromptCatalog {
        @Override
        public String materialPrompt(String alias) {
            return "表格 OCR V2.1";
        }

        @Override
        public PromptSnapshot materialSnapshot(String systemAlias, String userAlias, Map<String, String> vars) {
            String user = "页" + vars.getOrDefault("page_no", "") + "/" + vars.getOrDefault("page_total", "");
            return new PromptSnapshot(
                    "WF_MATERIAL",
                    systemAlias,
                    "V2.1",
                    user,
                    materialPrompt(systemAlias),
                    user,
                    null,
                    null,
                    userAlias == null || userAlias.isBlank()
                            ? CaseAnalysisPromptNodes.OCR_DEFAULT_USER
                            : userAlias,
                    "V1.0");
        }

        @Override
        public String documentOcrPrompt(Integer documentType) {
            return "";
        }
    }
}
