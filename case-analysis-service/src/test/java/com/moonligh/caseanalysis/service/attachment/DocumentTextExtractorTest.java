package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionService;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.PageRoute;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentTextExtractorTest {

    @Mock
    private MaterialRecognitionService materialRecognitionService;

    private DocumentTextExtractor extractor;

    @BeforeEach
    void setUp() {
        OcrProperties props = new OcrProperties();
        props.setOfficeRecognitionEnabled(true);
        extractor = new DocumentTextExtractor(materialRecognitionService, props);
    }

    @Test
    void extractsPlainTextViaRecognition() {
        when(materialRecognitionService.recognizePlain(any(), anyString(), anyBoolean()))
                .thenReturn(RecognitionResult.builder()
                        .fileName("案情.txt")
                        .status(RecognizeJobStatus.SUCCESS)
                        .pageTotal(1)
                        .pageSuccess(1)
                        .unreadablePages(List.of())
                        .warnings(List.of())
                        .pages(List.of())
                        .digest("【已识别摘录】\n原告张三诉被告李四借款未还。")
                        .digestTruncated(false)
                        .digestCharCount(20)
                        .continuousText("原告张三诉被告李四借款未还。")
                        .textForLegacy("原告张三诉被告李四借款未还。")
                        .sourceFormat("TXT")
                        .build());
        ExtractResult r = extractor.extract(
                "原告张三诉被告李四借款未还。".getBytes(StandardCharsets.UTF_8),
                "案情.txt",
                "text/plain");
        assertEquals(AttachmentExtractStatusEnum.OK, r.getStatus());
        assertTrue(r.getText().contains("张三"));
        assertTrue(r.getRecognition() != null);
    }

    @Test
    void prefersContinuousTextOverDigest() {
        when(materialRecognitionService.recognize(any(), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(RecognitionResult.builder()
                        .fileName("合同.pdf")
                        .status(RecognizeJobStatus.SUCCESS)
                        .pageTotal(2)
                        .pageSuccess(2)
                        .unreadablePages(List.of())
                        .warnings(List.of())
                        .pages(List.of())
                        .digest("【篇幅限制】摘要片段")
                        .digestTruncated(true)
                        .continuousText("全文第一条货款1452803元\n全文第二条交货四十天")
                        .textForLegacy("全文第一条货款1452803元\n全文第二条交货四十天")
                        .build());
        ExtractResult r = extractor.extract(new byte[] {1, 2, 3}, "合同.pdf", "application/pdf");
        assertEquals(AttachmentExtractStatusEnum.OK, r.getStatus());
        assertTrue(r.getText().contains("1452803"));
        assertTrue(r.getText().contains("四十天"));
        assertTrue(!r.getText().contains("篇幅限制"));
    }

    @Test
    void imageUsesRecognitionService() {
        when(materialRecognitionService.recognize(any(), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(RecognitionResult.builder()
                        .fileName("截图.png")
                        .status(RecognizeJobStatus.SUCCESS)
                        .pageTotal(1)
                        .pageSuccess(1)
                        .unreadablePages(List.of())
                        .warnings(List.of())
                        .pages(List.of(RecognizedPage.builder()
                                .pageNo(1)
                                .route(PageRoute.IMAGE)
                                .status(PageRecognizeStatus.SUCCESS)
                                .mergedText("转账金额10000元")
                                .build()))
                        .digest("【已识别摘录】\n转账金额10000元")
                        .digestTruncated(false)
                        .digestCharCount(20)
                        .continuousText("转账金额10000元")
                        .textForLegacy("转账金额10000元")
                        .build());

        ExtractResult r = extractor.extract(new byte[] {1, 2, 3}, "截图.png", "image/png");
        assertEquals(AttachmentExtractStatusEnum.OK, r.getStatus());
        assertTrue(r.getText().contains("10000"));
    }

    @Test
    void imageFailsWhenRecognitionFailed() {
        when(materialRecognitionService.recognize(any(), anyString(), anyString(), isNull(), anyBoolean()))
                .thenReturn(RecognitionResult.builder()
                        .fileName("截图.png")
                        .status(RecognizeJobStatus.FAILED)
                        .pageTotal(0)
                        .pageSuccess(0)
                        .unreadablePages(List.of())
                        .warnings(List.of("未配置 DashScope OCR，无法识别图片"))
                        .pages(List.of())
                        .digest("")
                        .digestTruncated(false)
                        .digestCharCount(0)
                        .textForLegacy("")
                        .build());
        ExtractResult r = extractor.extract(new byte[] {1, 2, 3}, "截图.png", "image/png");
        assertEquals(AttachmentExtractStatusEnum.FAILED, r.getStatus());
        assertTrue(r.getMessage().contains("DashScope") || r.getMessage().contains("识别"));
    }

    @Test
    void unsupportedExtFails() {
        ExtractResult r = extractor.extract(new byte[] {1}, "a.zip", "application/zip");
        assertEquals(AttachmentExtractStatusEnum.FAILED, r.getStatus());
    }

    @Test
    void legacyDocFailsWithHint() {
        ExtractResult r = extractor.extract(new byte[] {1, 2}, "合同.doc", "application/msword");
        assertEquals(AttachmentExtractStatusEnum.FAILED, r.getStatus());
        assertTrue(r.getMessage().contains("docx"));
    }
}
