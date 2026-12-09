package com.moonligh.caseanalysis.common.knowledge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SourceIdExactMatcherTest {

    @Test
    void sourceIdExactHitMatchesEvenWhenNameDiffers() {
        CitationClaim claim = CitationClaim.statute("hit-law-1", "其他法名", "1");
        StatuteHit hit = new StatuteHit("hit-law-1", "中华人民共和国民法典", "第526条", "同时履行");
        assertTrue(SourceIdExactMatcher.matchesStatute(claim, List.of(hit)));
    }

    @Test
    void unmatchedSourceIdDoesNotFallBackToNameAndArticle() {
        CitationClaim claim = CitationClaim.statute("missing", "中华人民共和国民法典", "第526条");
        StatuteHit hit = new StatuteHit("hit-law-1", "中华人民共和国民法典", "第526条", "");
        assertFalse(SourceIdExactMatcher.matchesStatute(claim, List.of(hit)));
    }

    @Test
    void rejectsDifferentArticleEvenWhenLawNameMatches() {
        CitationClaim claim = CitationClaim.statute("", "中华人民共和国民法典", "799");
        StatuteHit hit = new StatuteHit("hit-law-1", "中华人民共和国民法典", "第526条", "");
        assertFalse(SourceIdExactMatcher.matchesStatute(claim, List.of(hit)));
    }

    @Test
    void nullHitArticleDoesNotMatchClaimedArticle() {
        CitationClaim claim = CitationClaim.statute("", "中华人民共和国民法典", "第526条");
        StatuteHit hit = new StatuteHit("hit-law-1", "中华人民共和国民法典", null, "");
        assertFalse(SourceIdExactMatcher.matchesStatute(claim, List.of(hit)));
    }

    @Test
    void caseSourceIdExactHit() {
        CitationClaim claim = CitationClaim.caseRef("hit-case-0", "", "X", "", "");
        CaseHit hit = new CaseHit("hit-case-0", "(2019)吉0191民初855号", "A", "法院", "2019-01-01", "");
        assertTrue(SourceIdExactMatcher.matchesCase(claim, List.of(hit)));
    }

    @Test
    void caseNoExactHitWithoutSourceId() {
        CitationClaim claim = CitationClaim.caseRef("", "(2019)吉0191民初855号", "A", "", "");
        CaseHit hit = new CaseHit("", "(2019)吉0191民初855号", "A", "法院", "2019-01-01", "");
        assertTrue(SourceIdExactMatcher.matchesCase(claim, List.of(hit)));
    }
}

class LegalKnowledgeGatewayTest {

    @Test
    void snapshotPreservesSourceIds() {
        InMemoryLegalKnowledgeGateway gateway = new InMemoryLegalKnowledgeGateway();
        gateway.addStatute(new StatuteHit("hit-law-1", "中华人民共和国民法典", "第526条", "同时履行"));
        gateway.addCase(new CaseHit("hit-case-0", "(2019)吉0191民初855号", "A", "法院", "2019-01-01", ""));

        KnowledgeSnapshot snapshot = gateway.search(new KnowledgeQuery("货款", List.of(), KnowledgeKind.BOTH));

        assertEquals(1, snapshot.statutes().size());
        assertEquals("hit-law-1", snapshot.statutes().get(0).sourceId());
        assertEquals("hit-case-0", snapshot.cases().get(0).sourceId());
    }
}
