package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DisputeElaborateFallbackTest {

    @Test
    void triggersWhenP05CollapsesBelowHalf() {
        assertTrue(DisputeElaborateFallback.shouldFallback(4, 1));
        assertTrue(DisputeElaborateFallback.shouldFallback(3, 1));
        assertFalse(DisputeElaborateFallback.shouldFallback(4, 2));
        assertFalse(DisputeElaborateFallback.shouldFallback(2, 1));
        assertTrue(DisputeElaborateFallback.shouldFallback(3, 0));
    }

    @Test
    void prefersP04StructureAndKeepsMatchedElaboration() {
        List<CaseDisputeItem> p04 = new ArrayList<>();
        p04.add(item("d1", "验收是否完成？", ""));
        p04.add(item("d2", "质保金是否到期？", ""));
        p04.add(item("d3", "抗辩能否成立？", ""));

        List<CaseDisputeItem> p05 = List.of(item("d1", "验收是否完成？", "验收已完成，应支付二期款。"));

        List<CaseDisputeItem> out = DisputeElaborateFallback.resolve(p04, p05);
        assertEquals(3, out.size());
        assertEquals("验收已完成，应支付二期款。", find(out, "d1").getElaboration());
        assertEquals("", find(out, "d2").getElaboration());
        assertEquals("", find(out, "d3").getElaboration());
    }

    @Test
    void keepsP05WhenCountAdequate() {
        List<CaseDisputeItem> p04 = List.of(
                item("d1", "a", ""), item("d2", "b", ""), item("d3", "c", ""));
        List<CaseDisputeItem> p05 = List.of(
                item("d1", "a", "阐述1"),
                item("d2", "b", "阐述2"),
                item("d3", "c", "阐述3"));
        List<CaseDisputeItem> out = DisputeElaborateFallback.resolve(p04, p05);
        assertEquals(3, out.size());
        assertEquals("阐述2", find(out, "d2").getElaboration());
    }

    private static CaseDisputeItem item(String id, String title, String elaboration) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(id);
        d.setTitle(title);
        d.setElaboration(elaboration);
        d.setRetrievalQuery(title);
        d.setFactBasis("F01");
        return d;
    }

    private static CaseDisputeItem find(List<CaseDisputeItem> list, String id) {
        return list.stream().filter(d -> id.equals(d.getId())).findFirst().orElseThrow();
    }
}
