package com.moonligh.caseanalysis.service.caseanalysis.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AuthorityRefVerifierTest {

    private final AuthorityRefVerifier verifier = new AuthorityRefVerifier();

    @Test
    void normativeSearchAndProcessingPrecedeCaseSearch() {
        ResearchQuestion question = question();
        List<String> events = new ArrayList<>();

        AuthorityRefVerifier.Verification result = verifier.verify(
                question,
                () -> {
                    events.add("normative-search");
                    return List.of(verifiedStatute());
                },
                () -> {
                    events.add("case-search");
                    return List.of(auditableCase());
                },
                event -> events.add(event),
                "session-1",
                "2");

        assertEquals(List.of("normative-search", "normative-processed", "case-search"), events);
        assertTrue(result.authorityRefs().stream()
                .allMatch(ref -> ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED));
    }

    @Test
    void unresolvedAndInvalidAuthoritiesAreExcluded() {
        AuthorityRef verified = ref("verified", AuthorityRef.ValidationStatus.VERIFIED);
        AuthorityRef unresolved = ref("unresolved", AuthorityRef.ValidationStatus.UNRESOLVED);
        AuthorityRef invalid = ref("invalid", AuthorityRef.ValidationStatus.INVALID);

        assertEquals(List.of(verified), verifier.onlyVerified(List.of(verified, unresolved, invalid)));
    }

    @Test
    void noNormativeAuthorityProducesNoAuthorityCoverage() {
        ResearchQuestion question = question();

        AuthorityRefVerifier.Verification result = verifier.verify(
                question, List::of, List::of, event -> {}, "session-1", "2");

        assertEquals(ResearchQuestion.CoverageStatus.NO_AUTHORITY, result.question().getCoverageStatus());
        assertTrue(result.authorityRefs().isEmpty());
    }

    @Test
    void expiredMissingAnchorAndHistoricalCandidateRemainAuditableButNotVerified() {
        DocumentPanelItem expired = verifiedStatute();
        expired.setRetrievalHitId("expired");
        expired.setTimeliness("已失效");
        DocumentPanelItem noAnchor = verifiedStatute();
        noAnchor.setRetrievalHitId("no-anchor");
        noAnchor.setContent("");
        DocumentPanelItem historical = verifiedStatute();
        historical.setRetrievalHitId("historical");
        historical.setHistoricalCandidate(true);

        AuthorityRefVerifier.Verification result = verifier.verify(
                question(),
                () -> List.of(expired, noAnchor, historical),
                List::of,
                event -> {},
                "session-1",
                "2");

        assertTrue(result.authorityRefs().isEmpty());
        assertEquals(3, result.auditRefs().size());
        assertTrue(result.auditRefs().stream()
                .allMatch(ref -> ref.getValidationStatus() != AuthorityRef.ValidationStatus.VERIFIED));
        assertEquals("已失效", result.auditRefs().get(0).getEffectiveStatus());
    }

    private static ResearchQuestion question() {
        ResearchQuestion question = new ResearchQuestion();
        question.setRqId("rq-1");
        question.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.BOTH);
        question.setPriority(ResearchQuestion.Priority.CRITICAL);
        return question;
    }

    private static AuthorityRef ref(String id, AuthorityRef.ValidationStatus status) {
        AuthorityRef ref = new AuthorityRef();
        ref.setRetrievalHitId(id);
        ref.setValidationStatus(status);
        return ref;
    }

    private static DocumentPanelItem verifiedStatute() {
        DocumentPanelItem item = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第五百零九条",
                "当事人应当按照约定全面履行自己的义务，并遵循诚信原则履行通知、协助、保密等义务。", null);
        item.setRetrievalHitId("law-509");
        item.setEffectiveness("现行有效");
        item.setTimeliness("现行有效");
        return item;
    }

    private static DocumentPanelItem auditableCase() {
        DocumentPanelItem item = new DocumentPanelItem();
        item.setRetrievalHitId("case-1");
        item.setTitle("某合同纠纷案");
        item.setCaseNo("(2025)京01民终1号");
        item.setCourt("北京市第一中级人民法院");
        item.setDecisionDate("2025-01-01");
        item.setSummary("法院围绕付款条件是否成就进行审理并说明裁判理由。");
        return item;
    }
}
