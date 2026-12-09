package com.moonligh.caseanalysis.service.caseanalysis.authority;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AuthorityPrimaryPromotionTest {

    @Test
    void allowsPrimaryOnlyWithMarkerAndFormalFields() {
        var ok = new AuthorityCatalogStore.StagingRow(
                1L, "CIVIL_CODE", "中华人民共和国民法典", "第577条",
                "当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担违约责任。",
                "《民法典》第577条", "A_PRIMARY", "https://example",
                "核验通过 | " + AuthorityCatalogStore.ALLOW_A_PRIMARY_MARKER);
        assertThat(AuthorityCatalogStore.allowsPrimaryPromotion(ok)).isTrue();
    }

    @Test
    void rejectsPrimaryWithoutMarker() {
        var row = new AuthorityCatalogStore.StagingRow(
                1L, "CIVIL_CODE", "中华人民共和国民法典", "第577条",
                "足够长的正文内容足够长", "《民法典》第577条", "A_PRIMARY", null, "已审核");
        assertThat(AuthorityCatalogStore.allowsPrimaryPromotion(row)).isFalse();
    }

    @Test
    void rejectsInformalNameEvenWithMarker() {
        var row = new AuthorityCatalogStore.StagingRow(
                1L, "X", "内部备忘录", "第1条",
                "足够长的正文内容足够长", "内部备忘录第1条", "A_PRIMARY", null,
                AuthorityCatalogStore.ALLOW_A_PRIMARY_MARKER);
        assertThat(AuthorityCatalogStore.allowsPrimaryPromotion(row)).isFalse();
    }
}
