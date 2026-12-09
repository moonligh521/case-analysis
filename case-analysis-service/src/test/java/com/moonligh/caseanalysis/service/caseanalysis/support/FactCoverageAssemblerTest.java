package com.moonligh.caseanalysis.service.caseanalysis.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageReport;
import java.util.List;
import org.junit.jupiter.api.Test;

class FactCoverageAssemblerTest {

    private final FactCoverageAssembler assembler = new FactCoverageAssembler();

    @Test
    void fourStatesConflictAndStableHash() {
        EvidenceAnchor anchor = new EvidenceAnchor("a1", "1", "hash-1", 1, "b1", 0, 8);
        FactCoverageReport first = assembler.assemble("r1", "snap-1", List.of(
                new FactCoverageItem("f-c", "e1", EvidenceState.CONFIRMED, List.of(anchor), "", ""),
                new FactCoverageItem("f-i", "e2", EvidenceState.INFERRED, List.of(), "", ""),
                new FactCoverageItem("f-x", "e3", EvidenceState.CONFLICTED, List.of(), "g1", ""),
                new FactCoverageItem("f-m", "e4", EvidenceState.MISSING, List.of(), "", "")));
        assertEquals(EvidenceState.CONFIRMED, first.items().get(0).state());
        assertEquals(EvidenceState.INFERRED, first.items().get(1).state());
        assertEquals(EvidenceState.CONFLICTED, first.items().get(2).state());
        assertEquals("FACT_CONFLICT_UNRESOLVED", first.items().get(2).reasonCode());
        assertEquals(EvidenceState.MISSING, first.items().get(3).state());
        FactCoverageReport second = assembler.assemble("r1", "snap-1", first.items());
        assertEquals(first.canonicalHash(), second.canonicalHash());
        assertTrue(first.canonicalHash().length() >= 32);
        assertNotEquals("", first.canonicalHash());
    }
}
