package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.mock;

class MaterialRecognitionCacheServiceTest {

    @Test
    void disabledDoesNotHitOrStore() {
        OcrProperties props = new OcrProperties();
        props.setRecognizeCacheEnabled(false);
        MaterialRecognitionCacheService cache = newCache(props);

        RecognitionResult r = sample("abc", RecognizeJobStatus.SUCCESS);
        cache.put(r);
        assertTrue(cache.find("abc").isEmpty());
    }

    @Test
    void enabledWithoutDatabaseResultDoesNotHitMemory() {
        OcrProperties props = new OcrProperties();
        props.setRecognizeCacheEnabled(true);
        props.setRecognizePipelineVersion("v1");
        MaterialRecognitionCacheService cache = newCache(props);

        cache.put(sample("deadbeef", RecognizeJobStatus.SUCCESS));
        // MySQL 无结果时不再走进程内存缓存
        assertTrue(cache.find("deadbeef").isEmpty());
    }

    @Test
    void pipelineVersionChangeMisses() {
        OcrProperties props = new OcrProperties();
        props.setRecognizeCacheEnabled(true);
        props.setRecognizePipelineVersion("v1");
        MaterialRecognitionCacheService cache = newCache(props);
        cache.put(sample("cafe", RecognizeJobStatus.PARTIAL));

        props.setRecognizePipelineVersion("v2");
        assertTrue(cache.find("cafe").isEmpty());
    }

    @Test
    void failedNotCached() {
        OcrProperties props = new OcrProperties();
        props.setRecognizeCacheEnabled(true);
        MaterialRecognitionCacheService cache = newCache(props);
        cache.put(sample("fail", RecognizeJobStatus.FAILED));
        assertTrue(cache.find("fail").isEmpty());
    }

    @Test
    void ttlExpireAfterSeconds_defaultThirtyDays() {
        assertEquals(Optional.of(30L * 24 * 3600), MaterialRecognitionCacheService.ttlExpireAfterSeconds(30));
    }

    @Test
    void ttlExpireAfterSeconds_nonPositiveMeansDisabled() {
        assertTrue(MaterialRecognitionCacheService.ttlExpireAfterSeconds(0).isEmpty());
        assertTrue(MaterialRecognitionCacheService.ttlExpireAfterSeconds(-1).isEmpty());
    }

    private static MaterialRecognitionCacheService newCache(OcrProperties props) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        return new MaterialRecognitionCacheService(props, jdbc, mock(JdbcJsonCodec.class));
    }

    private static RecognitionResult sample(String hash, RecognizeJobStatus status) {
        return RecognitionResult.builder()
                .fileName("a.pdf")
                .contentHash(hash)
                .status(status)
                .pageTotal(1)
                .pageSuccess(status == RecognizeJobStatus.FAILED ? 0 : 1)
                .unreadablePages(List.of())
                .warnings(List.of())
                .pages(List.of())
                .digest("摘要")
                .digestTruncated(false)
                .digestCharCount(2)
                .digestStrategy("PRIORITY_V1")
                .digestPriorityPageCount(1)
                .digestIndexPageCount(0)
                .textForLegacy("摘要")
                .build();
    }
}
