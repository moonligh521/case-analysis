package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class P05OutputValidatorTest {

    @Test
    void repairsMissingEvidenceActionsAndBlocksUnsafeDue() {
        AuthorityCitation primary = new AuthorityCitation(
                "CC", "CC-626", "中华人民共和国民法典", "第626条", "《中华人民共和国民法典》第626条",
                "买受人应当支付价款", AuthorityLevel.A_PRIMARY, "v1");
        AuthorityCitation bg = new AuthorityCitation(
                "GUIDE", "G-1", "操作指引", "第1条", "某操作指引第1条", "参考写法",
                AuthorityLevel.C_BACKGROUND, "v1");
        LegalResearchSnapshot snapshot = new LegalResearchSnapshot(
                "snap1", "s1", "1", "2026.09.07.2",
                List.of(), List.of(primary, bg), List.of(), Instant.now(), 1L, 0);

        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("D1");
        item.setTitle("价款");
        item.setElaboration("依据某操作指引第1条，付款条件已成就，应当全额支付。未证明终验材料。");
        item.setAuthorityRefs(List.of("CC-626"));

        CaseDisputeItem template = new CaseDisputeItem();
        template.setId("D1");
        template.setElaboration("【审慎初步意见】模板内容，含未证明与补证。");
        template.setAuthorityRefs(List.of("CC-626"));

        List<CaseDisputeItem> out =
                new P05OutputValidator().validateAndRepair(List.of(item), List.of(template), snapshot);
        String text = out.get(0).getElaboration();
        assertThat(text).contains("系统校正");
        assertThat(text).containsAnyOf("补证", "待核", "未证明", "模板");
    }

    @Test
    void rejectsAuthorityRefsOutsideSnapshotWhitelist() {
        AuthorityCitation primary = new AuthorityCitation(
                "CC", "CC-626", "中华人民共和国民法典", "第626条", "《中华人民共和国民法典》第626条",
                "买受人应当支付价款", AuthorityLevel.A_PRIMARY, "v1");
        LegalResearchSnapshot snapshot = new LegalResearchSnapshot(
                "snap1", "s1", "1", "2026.09.07.2",
                List.of(), List.of(primary), List.of(), Instant.now(), 1L, 0);

        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("D1");
        item.setTitle("价款");
        item.setElaboration("模型自由发挥的阐述");
        item.setAuthorityRefs(List.of("CC-626", "FAKE-999", "某法/第1条"));

        CaseDisputeItem template = new CaseDisputeItem();
        template.setId("D1");
        template.setElaboration("【模板】仅引用快照法源。");
        template.setAuthorityRefs(List.of("CC-626"));

        List<CaseDisputeItem> out =
                new P05OutputValidator().validateAndRepair(List.of(item), List.of(template), snapshot);
        assertThat(out.get(0).getElaboration()).contains("模板");
        assertThat(out.get(0).getAuthorityRefs()).containsExactly("CC-626");
        assertThat(out.get(0).getElaboration()).contains("authorityRefs");
    }

    @Test
    void rejectsForeignStatuteInFreeTextEvenWhenAuthorityRefsLookValid() {
        AuthorityCitation primary = new AuthorityCitation(
                "CC", "CC-626", "中华人民共和国民法典", "第626条", "《中华人民共和国民法典》第626条",
                "买受人应当支付价款", AuthorityLevel.A_PRIMARY, "v1");
        LegalResearchSnapshot snapshot = new LegalResearchSnapshot(
                "snap1", "s1", "1", "2026.09.07.2",
                List.of(), List.of(primary), List.of(), Instant.now(), 1L, 0);

        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("D1");
        item.setTitle("价款");
        item.setElaboration("依据民法典第999条，应当支持原告请求。");
        item.setAuthorityRefs(List.of("CC-626"));

        CaseDisputeItem template = new CaseDisputeItem();
        template.setId("D1");
        template.setElaboration("【模板】审慎结论。");
        template.setAuthorityRefs(List.of("CC-626"));

        List<CaseDisputeItem> out =
                new P05OutputValidator().validateAndRepair(List.of(item), List.of(template), snapshot);
        assertThat(out.get(0).getElaboration()).contains("模板");
        assertThat(out.get(0).getElaboration()).contains("阐述正文含快照外法条");
        assertThat(out.get(0).getAuthorityRefs()).containsExactly("CC-626");
    }

    @Test
    void allowsMatchingSnapshotCitationInFreeText() {
        AuthorityCitation primary = new AuthorityCitation(
                "CC", "CC-626", "中华人民共和国民法典", "第626条", "《中华人民共和国民法典》第626条",
                "买受人应当支付价款", AuthorityLevel.A_PRIMARY, "v1");
        LegalResearchSnapshot snapshot = new LegalResearchSnapshot(
                "snap1", "s1", "1", "2026.09.07.2",
                List.of(), List.of(primary), List.of(), Instant.now(), 1L, 0);

        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("D1");
        item.setTitle("价款");
        item.setElaboration("依据《中华人民共和国民法典》第626条审慎分析，条件未证明，须补证。");
        item.setAuthorityRefs(List.of("CC-626"));

        List<CaseDisputeItem> out =
                new P05OutputValidator().validateAndRepair(List.of(item), null, snapshot);
        assertThat(out.get(0).getElaboration()).doesNotContain("回落模板");
        assertThat(out.get(0).getAuthorityRefs()).containsExactly("CC-626");
    }
}
