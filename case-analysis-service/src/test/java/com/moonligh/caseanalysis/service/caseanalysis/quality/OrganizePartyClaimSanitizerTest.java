package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizePartyClaimSanitizerTest {

    @Test
    void stripsParentheticalNotesFromPartyNames() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(
                List.of(
                        "苏州XXXX有限公司（合同乙方/供货方，我方代理；全称未完整识别，文件名出现“苏州创科”，需核对工商登记名称）"));
        snap.setDefendants(
                List.of("合肥XXXX有限公司(合同甲方/采购方，全称未完整识别，需核对工商登记名称)"));
        OrganizePartyClaimSanitizer.sanitize(snap);
        assertEquals(List.of("苏州XXXX有限公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥XXXX有限公司"), snap.getDefendants());
    }

    @Test
    void dropsAmbiguousThirdParties() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setThirdParties(
                List.of(
                        "项目方（合同第3页提及但未定义，身份及与本案付款关系待核）",
                        "合肥XX科技公司（酒泉验收表载明施工单位，与本案合肥某公司是否同一或关联主体不明）",
                        "张三"));
        OrganizePartyClaimSanitizer.sanitize(snap);
        assertEquals(List.of("张三"), snap.getThirdParties());
    }

    @Test
    void keepsOnlyRealClaims() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setClaims(
                List.of(
                        "【原告/苏州某公司】请求判令被告支付剩余合同款1,016,962.10元。",
                        "【被告/合肥某公司·可能抗辩】以项目方未支付、付款条件未成就为由拒付。",
                        "【第三人/项目方、合肥XX科技公司】身份及与本案关系待核，暂无明确诉求。"));
        OrganizePartyClaimSanitizer.sanitize(snap);
        assertEquals(1, snap.getClaims().size());
        assertTrue(snap.getClaims().get(0).contains("支付剩余合同款"));
    }
}
