package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.MaterialRecognitionCacheService;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.PageRoute;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AttachmentRecognitionHydratorTest {

    @Test
    void hydratesFromCacheWhenRecognitionMissing() {
        String hash = "abc123hash";
        RecognitionResult stored = RecognitionResult.builder()
                .fileName("证据.pdf")
                .contentHash(hash)
                .status(RecognizeJobStatus.SUCCESS)
                .pageTotal(1)
                .pageSuccess(1)
                .digest("【已识别摘录】\n借款500000元")
                .digestStrategy("PRIORITY_V4")
                .continuousText("借款500000元整，出借人张三。")
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("借款500000元整，出借人张三。")
                        .build()))
                .build();

        MaterialRecognitionCacheService cache = mock(MaterialRecognitionCacheService.class);
        when(cache.isEnabled()).thenReturn(true);
        when(cache.find(hash)).thenReturn(Optional.of(stored));

        AttachmentRecord rec = AttachmentRecord.builder()
                .attachmentId("a1")
                .fileName("证据.pdf")
                .contentHash(hash)
                .extractStatus(AttachmentExtractStatusEnum.OK)
                .recognition(null)
                .build();

        assertTrue(AttachmentRecognitionHydrator.hydrate(rec, cache));
        assertNotNull(rec.getRecognition());
        assertTrue(rec.getRecognition().getDigest().contains("500000"));
        assertEquals("PRIORITY_V4", rec.getDigestStrategy());
        assertTrue(rec.getPolishedText().contains("出借人张三"));
        assertTrue(!rec.getPolishedText().contains("已识别摘录"));
    }

    @Test
    void skipsWhenCacheDisabled() {
        MaterialRecognitionCacheService cache = mock(MaterialRecognitionCacheService.class);
        when(cache.isEnabled()).thenReturn(false);
        AttachmentRecord rec = AttachmentRecord.builder()
                .attachmentId("a1")
                .contentHash("abc")
                .build();
        assertFalse(AttachmentRecognitionHydrator.hydrate(rec, cache));
    }
}
