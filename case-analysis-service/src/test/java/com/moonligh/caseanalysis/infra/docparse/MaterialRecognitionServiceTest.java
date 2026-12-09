package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.infra.ocr.DashScopeVisionOcrClient;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.infra.ocr.PaddleAiStudioOcrClient;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class MaterialRecognitionServiceTest {

    @Mock
    private DashScopeVisionOcrClient visionOcrClient;

    @Mock
    private PaddleAiStudioOcrClient paddleOcrClient;

    private MaterialRecognitionService service;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(paddleOcrClient.isEnabled()).thenReturn(false);
        org.mockito.Mockito.lenient().when(paddleOcrClient.isProviderPaddle()).thenReturn(false);
        org.mockito.Mockito.lenient().when(paddleOcrClient.hasCredentials()).thenReturn(false);
        org.mockito.Mockito.lenient().when(visionOcrClient.hasCredentials()).thenReturn(true);
        org.mockito.Mockito.lenient().when(visionOcrClient.recognize(any())).thenAnswer(inv -> {
            com.moonligh.caseanalysis.infra.ocr.OcrRequest req = inv.getArgument(0);
            Optional<String> text = visionOcrClient.recognizeImage(
                    req.getImage(),
                    req.getMimeType(),
                    req.getModelOverride(),
                    req.getPromptStrategy() == null
                            ? OcrPromptStrategy.DEFAULT
                            : req.getPromptStrategy());
            return com.moonligh.caseanalysis.infra.ocr.PageOcrResult.builder()
                    .engine("dashscope")
                    .model("qwen3.8-max")
                    .status(text.isPresent()
                            ? com.moonligh.caseanalysis.infra.ocr.OcrRunStatus.SUCCESS
                            : com.moonligh.caseanalysis.infra.ocr.OcrRunStatus.EMPTY)
                    .rawText(text.orElse(""))
                    .blocks(List.of())
                    .warnings(List.of())
                    .build();
        });
        service = newService(baseProps());
    }

    private static OcrProperties baseProps() {
        OcrProperties p = new OcrProperties();
        p.setProvider("dashscope");
        p.setModel("qwen3.8-max");
        p.setMaxPdfPages(10);
        p.setDigestMaxChars(5000);
        p.setPageSummaryMaxChars(120);
        p.setMinGoodPageChars(40);
        p.setMinThinPageChars(8);
        p.setUnreadableMinChars(8);
        p.setRecognizeCacheEnabled(false);
        return p;
    }

    private MaterialRecognitionService newService(OcrProperties props) {
        PageLayoutVlAnalyzer vl = org.mockito.Mockito.mock(PageLayoutVlAnalyzer.class);
        org.mockito.Mockito.lenient().when(vl.isEnabled()).thenReturn(false);
        RecognizeJobLimiter limiter = new RecognizeJobLimiter(props);
        limiter.init();
        PageOcrExecutor pageOcr = new PageOcrExecutor(visionOcrClient, paddleOcrClient, props, vl);
        pageOcr.ensurePool();
        return new MaterialRecognitionService(
                visionOcrClient,
                paddleOcrClient,
                props,
                new MaterialRecognitionCacheService(props,
                        org.mockito.Mockito.mock(JdbcTemplate.class),
                        org.mockito.Mockito.mock(JdbcJsonCodec.class)),
                pageOcr,
                limiter,
                new RecognitionMetrics());
    }

    @Test
    void textOnlyPdfDoesNotCallVisionOcr() throws Exception {
        byte[] pdf = pdfWithTextPages(1);
        RecognitionResult r = service.recognizePdf(pdf, "合同.pdf");
        assertEquals(RecognizeJobStatus.SUCCESS, r.getStatus());
        assertEquals(1, r.getPageSuccess());
        assertEquals(PageRoute.TEXT, r.getPages().get(0).getRoute());
        assertTrue(r.getDigest().contains("50000") || r.getDigest().contains("CNY"));
        verify(visionOcrClient, never()).recognizeImage(any(), anyString());
    }

    @Test
    void mixedPdfSecondPageUsesOcr() throws Exception {
        when(visionOcrClient.isEnabled()).thenReturn(true);
        when(visionOcrClient.recognizeImage(any(), anyString(), isNull(), any(OcrPromptStrategy.class)))
                .thenReturn(Optional.of("WeChat transfer 12800 CNY 2024-03-01"));

        byte[] pdf = pdfTextThenBlank();
        RecognitionResult r = service.recognizePdf(pdf, "证据.pdf");
        assertTrue(r.getPageTotal() >= 2);
        assertEquals(PageRoute.TEXT, r.getPages().get(0).getRoute());
        assertEquals(PageRoute.IMAGE, r.getPages().get(1).getRoute());
        assertEquals(PageRecognizeStatus.SUCCESS, r.getPages().get(1).getStatus());
        assertTrue(r.getDigest().contains("12800") || r.getPages().get(1).getMergedText().contains("12800"));
        verify(visionOcrClient, atLeastOnce())
                .recognizeImage(any(), anyString(), isNull(), any(OcrPromptStrategy.class));
    }

    @Test
    void blankPageWithoutOcrMarkedUnreadable() throws Exception {
        when(visionOcrClient.isEnabled()).thenReturn(false);
        byte[] pdf = pdfTextThenBlank();
        RecognitionResult r = service.recognizePdf(pdf, "混排.pdf");
        assertEquals(RecognizeJobStatus.PARTIAL, r.getStatus());
        assertFalse(r.getUnreadablePages().isEmpty());
        assertTrue(r.getWarnings().stream().anyMatch(w -> w.contains("页")));
    }

    @Test
    void blankMultiPagePdfRunsOcrForEachPage() throws Exception {
        when(visionOcrClient.isEnabled()).thenReturn(true);
        when(visionOcrClient.recognizeImage(any(), anyString(), isNull(), any(OcrPromptStrategy.class)))
                .thenAnswer(inv -> Optional.of("OCR page text " + System.nanoTime()));

        OcrProperties local = baseProps();
        local.setMaxPdfPages(300);
        local.setPageParallelism(4);
        local.setDigestMaxChars(8000);
        local.setPageSummaryMaxChars(80);
        service = newService(local);

        byte[] pdf = pdfBlankPages(3);
        RecognitionResult r = service.recognizePdf(pdf, "scan.pdf");
        assertEquals(3, r.getPageTotal());
        assertEquals(3, r.getPageSuccess());
        assertEquals(RecognizeJobStatus.SUCCESS, r.getStatus());
        verify(visionOcrClient, atLeast(3)).recognize(any());
    }

    @Test
    void paddlePdfKeepsLayoutBlocksAndConfidence() throws Exception {
        when(paddleOcrClient.isEnabled()).thenReturn(true);
        OcrTextBlock block = OcrTextBlock.builder()
                .blockId("p1_b1")
                .pageNo(1)
                .rawText("产品名称 高清透明拼接屏")
                .normalizedText("产品名称 高清透明拼接屏")
                .bbox(BoundingBox.builder().x(10).y(20).width(300).height(40)
                        .pageWidth(1000).pageHeight(1400).build())
                .recognitionConfidence(0.96)
                .build();
        when(paddleOcrClient.recognizePagesDetailed(any(), anyString(), any(), any()))
                .thenReturn(Map.of(1, new PaddleAiStudioOcrClient.ParsedPage(
                        "产品名称 高清透明拼接屏\n数量 21\n单价 10200.00", List.of(block), 1000, 1400)));

        RecognitionResult result = service.recognizePdf(pdfBlankPages(1), "采购清单.pdf");

        RecognizedPage page = result.getPages().get(0);
        assertEquals("paddle", page.getOcrEngine());
        assertEquals(1, page.getBlocks().size());
        assertEquals(300, page.getBlocks().get(0).getBbox().getWidth());
        assertEquals(0.96, page.getOcrConfidence(), 0.0001);
    }

    @Test
    void watermarkOnlyOcrMarkedUnreadable() throws Exception {
        when(visionOcrClient.isEnabled()).thenReturn(true);
        when(visionOcrClient.recognizeImage(any(), anyString(), isNull(), any(OcrPromptStrategy.class)))
                .thenReturn(Optional.of("扫描全能王\nCamScanner\n"));

        byte[] pdf = pdfBlankPages(1);
        RecognitionResult r = service.recognizePdf(pdf, "watermark.pdf");
        assertEquals(RecognizeJobStatus.FAILED, r.getStatus());
        assertEquals(PageRecognizeStatus.UNREADABLE, r.getPages().get(0).getStatus());
        assertFalse(r.getUnreadablePages().isEmpty());
        assertFalse(r.getDigest().contains("扫描全能王"));
    }

    @Test
    void digestRespectsBudget() throws Exception {
        OcrProperties local = baseProps();
        local.setMaxPdfPages(5);
        local.setDigestMaxChars(120);
        local.setPageSummaryMaxChars(40);
        local.setMinGoodPageChars(20);
        service = newService(local);
        byte[] pdf = pdfWithTextPages(4);
        RecognitionResult r = service.recognizePdf(pdf, "长文.pdf");
        assertTrue(r.getDigest().length() <= 120, () -> "digestLen=" + r.getDigest().length());
        assertTrue(r.isDigestTruncated());
    }

    private static byte[] pdfBlankPages(int pages) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.setNonStrokingColor(Color.LIGHT_GRAY);
                    cs.addRect(80, 400, 220, 120);
                    cs.fill();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] pdfWithTextPages(int pages) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 12);
                    cs.newLineAtOffset(50, 750);
                    String ascii = ("Plaintiff claims payment of goods CNY 50000 and costs. Page " + (i + 1) + ". ")
                            .repeat(3);
                    cs.showText(ascii);
                    cs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] pdfTextThenBlank() throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage p1 = new PDPage(PDRectangle.A4);
            doc.addPage(p1);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(50, 750);
                String ascii = "Plaintiff claims payment of goods CNY 50000 and all litigation costs in full. "
                        .repeat(2);
                cs.showText(ascii);
                cs.endText();
            }
            PDPage p2 = new PDPage(PDRectangle.A4);
            doc.addPage(p2);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p2)) {
                cs.setNonStrokingColor(Color.LIGHT_GRAY);
                cs.addRect(100, 400, 200, 100);
                cs.fill();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
