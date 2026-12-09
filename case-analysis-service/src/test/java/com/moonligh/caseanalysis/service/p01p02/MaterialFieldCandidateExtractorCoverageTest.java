package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialFieldCandidateExtractorCoverageTest {

    @Test
    void extractsInvoiceDeliveryWarrantyAndPaymentFlow() {
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(3)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("发票号码：12345678 交付地点：酒泉仓库 质保期壹年 "
                        + "银行转账流水号 622202000011112 采购合同")
                .ocrConfidence(0.8)
                .build();
        List<MaterialFieldCandidate> fields = new MaterialFieldCandidateExtractor()
                .extract("c1", "att-1", "验收单.pdf", List.of(page));
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.INVOICE));
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.DELIVERY));
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.WARRANTY));
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.PAYMENT_FLOW));
        assertTrue(fields.stream().anyMatch(f -> f.getFieldType() == LegalFieldType.DOCUMENT_TYPE));
    }
}
