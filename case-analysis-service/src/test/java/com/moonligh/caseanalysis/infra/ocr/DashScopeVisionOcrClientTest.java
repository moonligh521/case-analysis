package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptNodes;
import com.moonligh.caseanalysis.infra.caprompt.MaterialPromptCatalog;
import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;
import com.moonligh.caseanalysis.infra.dashscope.BailianChatFactory;
import com.moonligh.caseanalysis.infra.dashscope.DashScopeCredentialCatalog;
import com.moonligh.caseanalysis.infra.dashscope.OcrModelLookup;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashScopeVisionOcrClientTest {

    @Test
    void disabledWithoutApiKey() {
        DashScopeCredentialCatalog catalog = mock(DashScopeCredentialCatalog.class);
        when(catalog.current()).thenReturn(new DashScopeCredentialCatalog.Cred("", "", "", "", false));
        OcrProperties props = new OcrProperties();
        props.setProvider("dashscope");
        DashScopeVisionOcrClient client =
                new DashScopeVisionOcrClient(
                        mock(BailianChatFactory.class), catalog, props, mock(OcrModelLookup.class), null);
        assertFalse(client.isEnabled());
    }

    @Test
    void enabledWithDashScopeKey() {
        DashScopeCredentialCatalog catalog = mock(DashScopeCredentialCatalog.class);
        when(catalog.current())
                .thenReturn(new DashScopeCredentialCatalog.Cred("sk-test", "https://x", "https://x/compatible-mode", "ws", true));
        OcrProperties props = new OcrProperties();
        props.setProvider("dashscope");
        DashScopeVisionOcrClient client =
                new DashScopeVisionOcrClient(
                        mock(BailianChatFactory.class), catalog, props, mock(OcrModelLookup.class), null);
        assertTrue(client.isEnabled());
    }

    @Test
    void stripCodeFence() {
        assertEquals("正文", DashScopeVisionOcrClient.stripCodeFence("```\n正文\n```"));
        assertEquals("普通", DashScopeVisionOcrClient.stripCodeFence("普通"));
    }

    @Test
    void resolvePromptUsesCatalogWithoutSchema() {
        MaterialPromptCatalog catalog = new StubMaterialPromptCatalog(
                Map.of("OCR_TABLE", "库内表格识别稿"), Map.of(), Map.of());
        DashScopeCredentialCatalog creds = mock(DashScopeCredentialCatalog.class);
        DashScopeVisionOcrClient client =
                new DashScopeVisionOcrClient(
                        mock(BailianChatFactory.class), creds, new OcrProperties(), mock(OcrModelLookup.class), catalog);
        assertEquals("库内表格识别稿", client.resolvePrompt(OcrPromptStrategy.TABLE));
        assertEquals("", client.resolvePrompt(OcrPromptStrategy.CHAT));
    }

    @Test
    void resolveSnapshotPrefersDocumentTypeHintOverLayout() {
        MaterialPromptCatalog catalog = new StubMaterialPromptCatalog(
                Map.of("OCR_TABLE", "版面表格识别稿"),
                Map.of(1, "起诉状 OCR 稿"),
                Map.of());
        DashScopeVisionOcrClient client =
                new DashScopeVisionOcrClient(
                        mock(BailianChatFactory.class),
                        mock(DashScopeCredentialCatalog.class),
                        new OcrProperties(),
                        mock(OcrModelLookup.class),
                        catalog);
        OcrRequest req = OcrRequest.builder()
                .image(new byte[] {1})
                .promptStrategy(OcrPromptStrategy.TABLE)
                .pageNo(1)
                .build();
        try {
            DocumentDraftOcrHint.set(1);
            assertEquals("起诉状 OCR 稿", client.resolveSnapshot(req).systemPrompt());
        } finally {
            DocumentDraftOcrHint.clear();
        }
        assertEquals("版面表格识别稿", client.resolveSnapshot(req).systemPrompt());
    }

    @Test
    void resolveSnapshotUsesSystemAndUserFromCatalog() {
        MaterialPromptCatalog catalog = new StubMaterialPromptCatalog(
                Map.of("OCR_TABLE", "表格OCR system"),
                Map.of(),
                Map.of("OCR_TABLE", new PromptSnapshot(
                        "WF_MATERIAL",
                        "OCR_TABLE",
                        "V1.2",
                        "h",
                        "表格OCR system",
                        "",
                        null,
                        null,
                        CaseAnalysisPromptNodes.OCR_DEFAULT_USER,
                        "V1.7")));
        DashScopeVisionOcrClient client =
                new DashScopeVisionOcrClient(
                        mock(BailianChatFactory.class),
                        mock(DashScopeCredentialCatalog.class),
                        new OcrProperties(),
                        mock(OcrModelLookup.class),
                        catalog);
        try {
            OcrPromptContext.run("合同.pdf", 5, () -> {
                PromptSnapshot snap = client.resolveSnapshot(OcrRequest.builder()
                        .image(new byte[] {1})
                        .promptStrategy(OcrPromptStrategy.TABLE)
                        .pageNo(2)
                        .build());
                assertEquals("表格OCR system", snap.systemPrompt());
                assertEquals("页2/5 合同.pdf", snap.userPrompt());
                assertEquals("OCR_TABLE", snap.aliasCode());
                assertEquals("OCR_DEFAULT_USER", snap.userAliasCode());
                assertEquals("V1.2", snap.versionNo());
                assertEquals("V1.7", snap.userVersionNo());
            });
        } finally {
            OcrPromptContext.clear();
        }
    }

    private static final class StubMaterialPromptCatalog implements MaterialPromptCatalog {
        private final Map<String, String> systemByAlias;
        private final Map<Integer, String> documentOcr;
        private final Map<String, PromptSnapshot> snapshotMeta;

        private StubMaterialPromptCatalog(
                Map<String, String> systemByAlias,
                Map<Integer, String> documentOcr,
                Map<String, PromptSnapshot> snapshotMeta) {
            this.systemByAlias = systemByAlias;
            this.documentOcr = documentOcr;
            this.snapshotMeta = snapshotMeta;
        }

        @Override
        public String materialPrompt(String alias) {
            return systemByAlias.getOrDefault(alias, "");
        }

        @Override
        public PromptSnapshot materialSnapshot(String systemAlias, String userAlias, Map<String, String> vars) {
            PromptSnapshot meta = snapshotMeta.get(systemAlias);
            String system = meta == null ? materialPrompt(systemAlias) : meta.systemPrompt();
            String version = meta == null ? "" : meta.versionNo();
            String userVersion = meta == null ? "" : meta.userVersionNo();
            String user = "页" + vars.getOrDefault("page_no", "") + "/" + vars.getOrDefault("page_total", "")
                    + (vars.getOrDefault("file_name", "").isBlank() ? "" : " " + vars.get("file_name"));
            return new PromptSnapshot(
                    "WF_MATERIAL",
                    systemAlias,
                    version,
                    user,
                    system,
                    user,
                    null,
                    null,
                    userAlias,
                    userVersion);
        }

        @Override
        public String documentOcrPrompt(Integer documentType) {
            return documentType == null ? "" : documentOcr.getOrDefault(documentType, "");
        }
    }
}
