package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class P11ProductionFixtureTest {
    @ParameterizedTest
    @ValueSource(strings = {"CONTRACT", "TORT"})
    void task3ThroughTask5FixtureKeepsNormalGapsPublishable(String domain) {
        var doc = P11TestFixtures.clean(domain);

        assertTrue(doc.getOrganize().getElements().stream()
                .anyMatch(e -> e.getSupportStatus() == SupportStatus.UNKNOWN
                        || e.getSupportStatus() == SupportStatus.UNSUPPORTED));
        assertTrue(doc.getOrganize().getCaseFacts().stream()
                .anyMatch(f -> f.getInformationState() == InformationState.USER_STATED
                        && f.getSourceRefs().stream().anyMatch(r -> r.type() == SourceRefType.USER_STATEMENT)));
        assertTrue(doc.getAuthorityRefs().stream().anyMatch(a -> a.getSourceRefs().stream()
                .anyMatch(r -> r.type() == SourceRefType.RETRIEVAL_HIT)));
        assertTrue(doc.getIssueConclusions().stream().anyMatch(c -> c.getConclusionType() != null));
        assertTrue(doc.getResults().getOpinion().getSections().stream()
                .allMatch(row -> row.containsKey("canonicalIds") && row.containsKey("sourceRefs")));

        var issues = DeterministicP11Audit.standard().audit(P11ValidationContext.from(doc));
        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER), issues.toString());
    }
}
