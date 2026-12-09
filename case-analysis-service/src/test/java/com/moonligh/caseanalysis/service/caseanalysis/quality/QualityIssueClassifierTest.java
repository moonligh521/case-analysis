package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityIssueClassifierTest {

    private final QualityIssueClassifier classifier = new QualityIssueClassifier();

    @Test
    void paymentUnprovenIsExternalEvidence() {
        assertEquals(
                QualityIssueDisposition.EXTERNAL_EVIDENCE,
                classifier.classify(new CaseGuardIssue(
                        "PAYMENT_CONDITION_UNPROVEN", "BLOCK", "paymentPhases.2", "未证明到期")));
        assertFalse(classifier.allowsAutoRepair(QualityIssueDisposition.EXTERNAL_EVIDENCE));
    }

    @Test
    void citationUnresolvedIsRetrievalGap() {
        assertEquals(
                QualityIssueDisposition.RETRIEVAL_GAP,
                classifier.classify(new CaseGuardIssue(
                        "CITATION_UNRESOLVED", "BLOCK", "lawApply", "未绑定具体条文")));
        assertFalse(classifier.allowsAutoRepair(QualityIssueDisposition.RETRIEVAL_GAP));
    }

    @Test
    void partyNamePendingIsIdentity() {
        assertEquals(
                QualityIssueDisposition.IDENTITY_PENDING_VERIFY,
                classifier.classify(new CaseGuardIssue(
                        "PARTY_NAME_PENDING_VERIFY", "WARN", "organize.parties", "主体待核")));
        assertFalse(classifier.allowsAutoRepair(QualityIssueDisposition.IDENTITY_PENDING_VERIFY));
    }

    @Test
    void emptyShellIsRegenerateOnce() {
        assertEquals(
                QualityIssueDisposition.REGENERATE_ONCE,
                classifier.classify(new CaseGuardIssue("EMPTY_SHELL", "BLOCK", "opinion", "空壳")));
        assertTrue(classifier.allowsAutoRepair(QualityIssueDisposition.REGENERATE_ONCE));
    }

    @Test
    void citationScrubbedIsPatch() {
        assertEquals(
                QualityIssueDisposition.PATCH,
                classifier.classify(new CaseGuardIssue(
                        "CITATION_SCRUBBED", "WARN", "judgment", "已剔除未绑定案号")));
        assertTrue(classifier.allowsInMemoryPatch(QualityIssueDisposition.PATCH));
    }

    @Test
    void p03PaymentPhaseIsRegenerateOnce() {
        assertEquals(
                QualityIssueDisposition.REGENERATE_ONCE,
                classifier.classify(new CaseGuardIssue(
                        "P03_PAYMENT_PHASE_INCOMPLETE", "BLOCK", "organize", "付款期不完整")));
    }

    @Test
    void articleUnresolvedIsRetrievalGap() {
        assertEquals(
                QualityIssueDisposition.RETRIEVAL_GAP,
                classifier.classify(new CaseGuardIssue(
                        "ARTICLE_UNRESOLVED", "BLOCK", "lawApply", "未取得具体条文")));
    }

    @Test
    void evidenceNotInUploadsIsExternal() {
        assertEquals(
                QualityIssueDisposition.EXTERNAL_EVIDENCE,
                classifier.classify(new CaseGuardIssue(
                        "EVIDENCE_NOT_IN_UPLOADS", "BLOCK", "evidence", "清单项不在上传材料")));
    }

    @Test
    void citationSourceNotInSnapshotIsPatch() {
        assertEquals(
                QualityIssueDisposition.PATCH,
                classifier.classify(new CaseGuardIssue(
                        "CITATION_SOURCE_NOT_IN_SNAPSHOT", "BLOCK", "judgment", "非法 sourceId")));
        assertTrue(classifier.allowsInMemoryPatch(QualityIssueDisposition.PATCH));
    }
}
