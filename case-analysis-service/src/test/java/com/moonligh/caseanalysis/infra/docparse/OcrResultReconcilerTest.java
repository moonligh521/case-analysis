package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import org.junit.jupiter.api.Test;

class OcrResultReconcilerTest {
    @Test void amountMismatchRequiresReviewAndDoesNotAutoSelect(){
        RecognizedPage page=RecognizedPage.builder().pageNo(1).nativeText("人民币1,000,000元")
                .ocrText("人民币100,000元").build();
        List<OcrConflict> conflicts=OcrResultReconciler.reconcile(List.of(page));
        assertTrue(conflicts.size()>=2);
        assertTrue(conflicts.stream().allMatch(c->c.isRequiresReview()&&c.getSelectedValue()==null));
    }
    @Test void primarySecondaryMismatchIsPreservedForHumanDecision(){
        RecognizedPage page=RecognizedPage.builder().pageNo(3).ocrText("货款500,000元")
                .secondaryOcrText("货款50,000元").build();
        List<OcrConflict> conflicts=OcrResultReconciler.reconcile(List.of(page));
        assertTrue(conflicts.stream().anyMatch(c->"PRIMARY_SECONDARY_MISMATCH".equals(c.getConflictType())));
        assertTrue(conflicts.stream().allMatch(c->c.getSelectedValue()==null));
    }
}
