package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.infra.ocr.DashScopeVisionOcrClient;
import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.infra.ocr.OcrRequest;
import com.moonligh.caseanalysis.infra.ocr.OcrRunStatus;
import com.moonligh.caseanalysis.infra.ocr.PageOcrResult;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 兜底必须同时换模型与换策略：版面判错时沿用同一 prompt，主调用与兜底会犯同一个错误。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PageOcrExecutorFallbackTest {

    private static final byte[] PNG = new byte[] {1, 2, 3};
    private static final String CONTRACT_COVER = "科普展品采购项目采购合同书 甲方：合肥某公司 乙方：苏州某公司";

    @Mock
    private DashScopeVisionOcrClient visionOcrClient;

    private OcrProperties props;
    private PageOcrExecutor executor;

    @BeforeEach
    void setUp() {
        props = new OcrProperties();
        props.setModel("qwen-vl-max");
        props.setFallbackModel("qwen-vl-plus");
        props.setUnreadableMinChars(8);
        executor = new PageOcrExecutor(visionOcrClient, null, props, null);
    }

    /** 正文封面被误判为聊天截图：兜底必须换回整页通用 prompt。 */
    @Test
    void fallbackDowngradesChatStrategyToDefault() {
        when(visionOcrClient.recognizeImage(any(), eq("image/png"), isNull(), eq(OcrPromptStrategy.CHAT)))
                .thenReturn(Optional.of("合同"));
        when(visionOcrClient.recognizeImage(
                        any(), eq("image/png"), eq("qwen-vl-plus"), eq(OcrPromptStrategy.DEFAULT)))
                .thenReturn(Optional.of(CONTRACT_COVER));

        String out = executor.runOcrWithFallback(PNG, "image/png", 1, OcrPromptStrategy.CHAT);

        assertEquals(CONTRACT_COVER, out);
        verify(visionOcrClient)
                .recognizeImage(any(), eq("image/png"), eq("qwen-vl-plus"), eq(OcrPromptStrategy.DEFAULT));
    }

    /** 单页卡死不得拖住整份文件：超时即按 UNREADABLE 收口，其余页照常返回。 */
    @Test
    void hangingPageIsCutOffAtTimeoutInsteadOfBlockingWholeFile() {
        props.setLayoutAwareEnabled(false);
        props.setPageParallelism(2);
        props.setPageOcrTimeoutSeconds(1);
        props.setPageOcrTimeoutRetryEnabled(false);
        when(visionOcrClient.hasCredentials()).thenReturn(true);
        when(visionOcrClient.recognize(any(OcrRequest.class))).thenAnswer(inv -> {
            Thread.sleep(20_000);
            return PageOcrResult.builder()
                    .engine("dashscope")
                    .status(OcrRunStatus.SUCCESS)
                    .rawText(CONTRACT_COVER)
                    .build();
        });
        RecognizedPage[] slot = new RecognizedPage[1];
        ConcurrentLinkedQueue<String> notes = new ConcurrentLinkedQueue<>();

        long started = System.currentTimeMillis();
        executor.runJobs(
                List.of(new PageOcrExecutor.OcrJob(
                        0, 1, PageRoute.IMAGE, "", NativeTextQualityScorer.Quality.EMPTY, PNG)),
                slot,
                notes,
                (done, total) -> {},
                new AtomicInteger(),
                1);
        long elapsedMs = System.currentTimeMillis() - started;

        assertTrue(elapsedMs < 10_000, "超时页不应把整份文件拖住，实际 " + elapsedMs + "ms");
        assertEquals(PageRecognizeStatus.UNREADABLE, slot[0].getStatus());
        assertTrue(
                notes.stream().anyMatch(n -> n.contains("超时")),
                "应留下超时记录供用户回看原件：" + notes);
    }

    /** 主调用已是通用 prompt 仍失败时，重复同一 prompt 无意义，改走分区合并。 */
    @Test
    void fallbackSwitchesDefaultStrategyToMixed() {
        when(visionOcrClient.recognizeImage(any(), eq("image/png"), isNull(), eq(OcrPromptStrategy.DEFAULT)))
                .thenReturn(Optional.of("验收单"));
        when(visionOcrClient.recognizeImage(
                        any(), eq("image/png"), eq("qwen-vl-plus"), eq(OcrPromptStrategy.MIXED)))
                .thenReturn(Optional.of(CONTRACT_COVER));

        String out = executor.runOcrWithFallback(PNG, "image/png", 1, OcrPromptStrategy.DEFAULT);

        assertEquals(CONTRACT_COVER, out);
    }
}
