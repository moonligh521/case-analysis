package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceSupplementMatcherTest {

    private final EvidenceSupplementMatcher matcher = new EvidenceSupplementMatcher();

    @Test
    void finalAcceptanceFileResolvesAcceptanceTask() {
        CaseAnalysisSessionDocument doc = baseDoc();
        EvidenceSupplementTask task = pending("ACCEPTANCE", List.of("最终验收报告", "验收结论"));
        doc.setEvidenceSupplementTasks(new ArrayList<>(List.of(task)));
        PendingCheck check = new PendingCheck();
        check.setCheckId("FINAL_ACCEPTANCE");
        check.setSemanticTopic("ACCEPTANCE");
        check.setMessage("待补本合同终验报告");
        check.setStatus("PENDING");
        doc.getOrganize().setPendingCheckItems(new ArrayList<>(List.of(check)));

        var result = matcher.matchAndResolve(
                doc,
                List.of(new EvidenceSupplementMatcher.AttachmentHint("att-final", "本合同终验报告.pdf")));

        assertEquals(1, result.resolved());
        assertEquals("RESOLVED", task.getStatus());
        assertTrue(task.getEvidenceIds().contains("att-final"));
        assertEquals("RESOLVED", check.getStatus());
    }

    @Test
    void bankFlowResolvesPaymentTask() {
        CaseAnalysisSessionDocument doc = baseDoc();
        EvidenceSupplementTask task = pending("PAYMENT", List.of("付款流水", "对账单"));
        doc.setEvidenceSupplementTasks(new ArrayList<>(List.of(task)));

        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("att-pay", "被告已付款银行流水.xlsx")));

        assertEquals("RESOLVED", task.getStatus());
    }

    @Test
    void partyTaskLinksEvidenceButDoesNotAutoResolve() {
        CaseAnalysisSessionDocument doc = baseDoc();
        EvidenceSupplementTask task = pending("PARTY_IDENTITY", List.of("合同签章页", "营业执照"));
        doc.setEvidenceSupplementTasks(new ArrayList<>(List.of(task)));

        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("att-lic", "营业执照.pdf")));

        assertEquals("PENDING", task.getStatus());
        assertTrue(task.getEvidenceIds().contains("att-lic"));
    }

    private static CaseAnalysisSessionDocument baseDoc() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        doc.setOrganize(new CaseOrganizeSnapshot());
        return doc;
    }

    private static EvidenceSupplementTask pending(String category, List<String> docs) {
        EvidenceSupplementTask t = new EvidenceSupplementTask();
        t.setTaskId("t-" + category);
        t.setCategory(category);
        t.setStatus("PENDING");
        t.setRequiredDocuments(new ArrayList<>(docs));
        t.setEvidenceIds(new ArrayList<>());
        t.setAffectedFactIds(new ArrayList<>());
        return t;
    }
}
