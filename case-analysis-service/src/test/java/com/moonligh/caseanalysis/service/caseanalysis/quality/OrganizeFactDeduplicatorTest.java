package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeFactDeduplicatorTest {

    @Test
    void sameClauseMergesSourcesAndKeepsPages() {
        OrganizeFactDeduplicator.OrganizeFact a = OrganizeFactDeduplicator.OrganizeFact.builder()
                .factType("PAYMENT")
                .normalizedValue("3.2初验后支付30%")
                .text("3.2、乙方应在初验合格后30日内支付合同价款30%。")
                .sourceIds(List.of("f-a"))
                .pages(List.of(3))
                .build();
        OrganizeFactDeduplicator.OrganizeFact b = OrganizeFactDeduplicator.OrganizeFact.builder()
                .factType("PAYMENT")
                .normalizedValue("3.2初验后支付30%")
                .text("乙方应在初验合格后30日内支付合同价款30%。")
                .sourceIds(List.of("f-b"))
                .pages(List.of(4))
                .build();

        List<OrganizeFactDeduplicator.OrganizeFact> out =
                OrganizeFactDeduplicator.merge(List.of(a, b));

        assertEquals(1, out.size());
        assertTrue(out.get(0).getSourceIds().containsAll(List.of("f-a", "f-b")));
        assertTrue(out.get(0).getPages().containsAll(List.of(3, 4)));
    }

    @Test
    void differentFactTypesAreNotMerged() {
        OrganizeFactDeduplicator.OrganizeFact pay = OrganizeFactDeduplicator.OrganizeFact.builder()
                .factType("PAYMENT")
                .normalizedValue("已付首期")
                .sourceIds(List.of("f1"))
                .pages(List.of(1))
                .build();
        OrganizeFactDeduplicator.OrganizeFact accept = OrganizeFactDeduplicator.OrganizeFact.builder()
                .factType("ACCEPTANCE")
                .normalizedValue("已付首期")
                .sourceIds(List.of("f2"))
                .pages(List.of(2))
                .build();
        assertEquals(2, OrganizeFactDeduplicator.merge(List.of(pay, accept)).size());
    }
}
