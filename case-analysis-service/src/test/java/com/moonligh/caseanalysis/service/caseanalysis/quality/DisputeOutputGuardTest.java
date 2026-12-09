package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 争议输出硬校验：P04 清空阐述并截断字段，P05 截断阐述，条数最多 6 且不足 3 不补造。
 */
class DisputeOutputGuardTest {

    @Test
    void guardP04_clearsElaborationAndTruncates() {
        /** 构造超长短字段且带阐述的 P04 候选。 */
        CaseDisputeItem d = new CaseDisputeItem();
        d.setTitle("x".repeat(40));
        d.setFactBasis("y".repeat(100));
        d.setRetrievalQuery("z".repeat(80));
        d.setElaboration("不应出现");
        /** P04 守卫必须截断并清空阐述。 */
        List<CaseDisputeItem> out = DisputeOutputGuard.guardP04(List.of(d));
        assertEquals(30, out.get(0).getTitle().length());
        assertEquals(80, out.get(0).getFactBasis().length());
        assertEquals(60, out.get(0).getRetrievalQuery().length());
        assertEquals("", out.get(0).getElaboration());
    }

    @Test
    void guardP05_truncatesElaborationNotClear() {
        /** P05 允许阐述，但超过 800 必须硬截断。 */
        CaseDisputeItem d = new CaseDisputeItem();
        d.setTitle("x".repeat(40));
        d.setFactBasis("y".repeat(100));
        d.setRetrievalQuery("z".repeat(80));
        d.setElaboration("e".repeat(900));
        List<CaseDisputeItem> out = DisputeOutputGuard.guardP05(List.of(d));
        assertEquals(30, out.get(0).getTitle().length());
        assertEquals(80, out.get(0).getFactBasis().length());
        assertEquals(60, out.get(0).getRetrievalQuery().length());
        assertEquals(800, out.get(0).getElaboration().length());
        assertEquals("e".repeat(800), out.get(0).getElaboration());
    }

    @Test
    void guardP04_clampsToMaxSixAndDoesNotPad() {
        /** 多于 6 条只留前 6；少于 3 条不编造补齐。 */
        List<CaseDisputeItem> seven = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            CaseDisputeItem item = new CaseDisputeItem();
            item.setId("d" + i);
            item.setTitle("焦点" + i);
            seven.add(item);
        }
        List<CaseDisputeItem> clamped = DisputeOutputGuard.guardP04(seven);
        assertEquals(6, clamped.size());
        assertEquals("d1", clamped.get(0).getId());
        assertEquals("d6", clamped.get(5).getId());

        List<CaseDisputeItem> two = seven.subList(0, 2);
        List<CaseDisputeItem> unpadded = DisputeOutputGuard.guardP04(two);
        assertEquals(2, unpadded.size());
    }

    @Test
    void guardP04_nullAndBlankFieldsAreSafe() {
        /** 空列表与空字段不得抛异常，阐述仍强制空串。 */
        assertTrue(DisputeOutputGuard.guardP04(null).isEmpty());
        CaseDisputeItem d = new CaseDisputeItem();
        List<CaseDisputeItem> out = DisputeOutputGuard.guardP04(List.of(d));
        assertEquals(1, out.size());
        assertEquals("", out.get(0).getElaboration());
        assertEquals("", out.get(0).getTitle());
        assertEquals("", out.get(0).getFactBasis());
        assertEquals("", out.get(0).getRetrievalQuery());
    }

    @Test
    void guardP04_doesNotMutateInput() {
        /** 截断写到副本，调用方原对象保持超长，以免误改会话草稿。 */
        CaseDisputeItem d = new CaseDisputeItem();
        d.setTitle("x".repeat(40));
        d.setElaboration("不应出现");
        DisputeOutputGuard.guardP04(List.of(d));
        assertEquals(40, d.getTitle().length());
        assertEquals("不应出现", d.getElaboration());
    }

    @Test
    void guardPreservesCanonicalAndExistingStructuredFields() {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId("display-1");
        d.setCanonicalIssueId("issue-1");
        d.setIssueCode("OBLIGATION_TRIGGER");
        d.setFactIds(List.of("fact-1"));
        d.setPaymentPhaseNos(List.of("P1"));
        d.setOpenConditions(List.of("待核"));
        d.setDisputeType("LAW");
        d.setPriority(3);
        d.setAuthorityRefs(List.of("law-1"));
        d.setCounterAuthorityRefs(List.of("law-2"));
        d.setConclusionType("CONDITIONAL");
        d.setConclusionConditions(List.of("条件"));
        d.setConclusionNextActions(List.of("动作"));
        d.setPartyArguments(java.util.Map.of("CLAIMANT", "主张", "RESPONDENT", "抗辩"));

        CaseDisputeItem out = DisputeOutputGuard.guardP05(List.of(d)).get(0);

        assertEquals("issue-1", out.getCanonicalIssueId());
        assertEquals(List.of("P1"), out.getPaymentPhaseNos());
        assertEquals(List.of("待核"), out.getOpenConditions());
        assertEquals(List.of("law-1"), out.getAuthorityRefs());
        assertEquals(List.of("law-2"), out.getCounterAuthorityRefs());
        assertEquals("CONDITIONAL", out.getConclusionType());
        assertEquals(2, out.getPartyArguments().size());
    }
}
