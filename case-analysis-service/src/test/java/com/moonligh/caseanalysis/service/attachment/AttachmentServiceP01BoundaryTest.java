package com.moonligh.caseanalysis.service.attachment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService;
import com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AttachmentServiceP01BoundaryTest {

    @Test
    void uploadIngestP01StoresOnlyPageQualityAndNeverSemanticCandidates() {
        AttachmentServiceImpl service = mock(AttachmentServiceImpl.class, CALLS_REAL_METHODS);
        MaterialConfirmationService confirmations = spy(new MaterialConfirmationService());
        ReflectionTestUtils.setField(service, "materialConfirmationService", confirmations);
        ReflectionTestUtils.setField(service, "p01ExtractionService", new P01MaterialExtractionService());
        RecognitionResult recognition = RecognitionResult.builder().pages(List.of()).build();
        AttachmentRecord record = AttachmentRecord.builder()
                .attachmentId("a1").fileName("合同.pdf").recognition(recognition).build();

        service.ingestP01(record, recognition);

        verify(confirmations).replacePageQualities("a1", List.of());
        verify(confirmations, never()).replaceCandidates(any(), anyList());
        verify(confirmations, never()).confirmMaterialFacts(any(), any(), anyList(), any());
    }

    @Test
    void onlineAttachmentIngestionDependsOnSharedProductionP01Service() throws Exception {
        Field field = AttachmentServiceImpl.class.getDeclaredField("p01ExtractionService");
        org.junit.jupiter.api.Assertions.assertEquals(P01MaterialExtractionService.class, field.getType());
    }
}
