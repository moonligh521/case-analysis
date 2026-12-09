package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import org.junit.jupiter.api.Test;

class LegalIssueClassifierTest {

    private final LegalIssueClassifier classifier = new LegalIssueClassifier();

    @Test
    void classifiesPaymentConditionFromThirdPartyPayment() {
        CaseDisputeItem dispute = dispute("第三人付款条件是否阻却货款请求");
        LegalIssueClassifier.Classification c = classifier.classify(dispute);
        assertEquals("PAYMENT_CONDITION", c.primaryType());
        assertTrue(c.score() >= 0.5);
        assertFalse(c.mixed());
    }

    @Test
    void classifiesDeliveryAcceptance() {
        LegalIssueClassifier.Classification c = classifier.classify(dispute("到货签收与验收是否构成付款条件"));
        assertEquals("DELIVERY_ACCEPTANCE", c.primaryType());
    }

    @Test
    void classifiesWarrantyRetainage() {
        LegalIssueClassifier.Classification c = classifier.classify(dispute("质保期起算与尾款支付条件"));
        assertEquals("WARRANTY_RETAINAGE", c.primaryType());
    }

    @Test
    void detectsMixedIssueTypesAndLowersPrimaryConfidence() {
        CaseDisputeItem dispute = dispute("验收未完成且质保尾款与第三人付款条件均未成就时能否解除合同并主张违约金");
        LegalIssueClassifier.Classification c = classifier.classify(dispute);
        assertTrue(c.mixed());
        assertTrue(c.matchedTypes().size() >= 2);
        assertTrue(c.score() < 0.5);
    }

    @Test
    void unknownIssueFallsBackToGeneralWithLowScore() {
        LegalIssueClassifier.Classification c = classifier.classify(dispute("管辖权异议是否成立"));
        assertEquals("GENERAL_CONTRACT", c.primaryType());
        assertTrue(c.score() < 0.45);
    }

    @Test
    void ignoresRetrievalQueryWhenClassifying() {
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setId("issue-1");
        dispute.setTitle("管辖权异议是否成立");
        dispute.setRetrievalQuery("第三人付款 付款条件 价款请求");
        LegalIssueClassifier.Classification c = classifier.classify(dispute);
        assertEquals("GENERAL_CONTRACT", c.primaryType());
    }

    private static CaseDisputeItem dispute(String title) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("issue-1");
        item.setTitle(title);
        item.setRetrievalQuery(title);
        return item;
    }
}
