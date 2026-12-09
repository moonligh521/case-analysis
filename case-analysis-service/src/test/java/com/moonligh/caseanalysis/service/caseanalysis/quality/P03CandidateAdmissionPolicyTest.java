package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03CandidateAdmissionPolicyTest {

    private final P03CandidateAdmissionPolicy policy = new P03CandidateAdmissionPolicy();

    @Test
    void dropsContractSummaryRestatement() {
        String summary = "2022年7月11日双方签订科普展品采购合同，合同总价1452803元，约定分四期付款。";
        P03CandidateContext ctx = new P03CandidateContext(
                summary, List.of("[用户陈述] " + summary), List.of(), List.of(), null, null, null, null);
        P03CandidateAdmission sale = policy.assess(
                "用户确认：双方已签订采购合同，合同总价1452803元，分四期付款", ctx);
        assertThat(sale.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);
        assertThat(sale.reason()).isEqualTo("SYNC_SUMMARY_DUPLICATE");

        String serviceSummary = "甲方委托乙方提供运维服务，服务期限一年，费用按季度结算。";
        P03CandidateAdmission service = policy.assess(
                "双方订立运维服务合同，期限一年，按季度结算费用",
                new P03CandidateContext(serviceSummary, List.of(), List.of(), List.of(), null, null, null, null));
        assertThat(service.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);

        String leaseSummary = "出租方与承租方签订房屋租赁合同，月租金8000元，租期两年。";
        P03CandidateAdmission lease = policy.assess(
                "双方签订房屋租赁合同，约定月租金8000元、租期两年",
                new P03CandidateContext(leaseSummary, List.of(), List.of(), List.of(), null, null, null, null));
        assertThat(lease.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);
    }

    @Test
    void dropsMetadataRegardlessOfCourtName() {
        P03CandidateContext ctx = new P03CandidateContext(
                "尚欠货款", List.of(), List.of(), List.of(), "北京市海淀区人民法院", "张强", "（2024）京0108民初1号", null);
        P03CandidateAdmission a = policy.assess("法院填写为北京市海淀区人民法院、法官填写为张强", ctx);
        assertThat(a.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);
        assertThat(a.reason()).isEqualTo("METADATA_ONLY");

        P03CandidateAdmission b = policy.assess("承办法院为上海市浦东新区人民法院，案号（2023）沪0115民初88号", ctx);
        assertThat(b.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);
        assertThat(b.reason()).isEqualTo("METADATA_ONLY");
    }

    @Test
    void mergesPaymentConditionToExistingCheck() {
        PendingCheck payment = PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97, "CONTRACT", "待补：项目方支付97%凭证", "impact", "test");
        PendingCheck invoice = PendingCheckFactory.deterministic(
                PendingCheckIds.INVOICE_AND_DELIVERY, "CONTRACT", "待补：发票送达", "impact", "test");
        PendingCheck flow = PendingCheckFactory.deterministic(
                PendingCheckIds.PAID_AMOUNT_FLOW, "CONTRACT", "待补：流水核销", "impact", "test");
        P03CandidateContext ctx = new P03CandidateContext(
                "请求支付欠款", List.of(), List.of(), List.of(payment, invoice, flow), null, null, null, null);

        assertThat(policy.assess("补项目方支付97%回款凭证", ctx).decision())
                .isEqualTo(P03CandidateAdmission.Decision.MERGE_DETERMINISTIC);
        assertThat(policy.assess("补项目方支付97%回款凭证", ctx).targetCheckId())
                .isEqualTo(PendingCheckIds.PROJECT_PAYMENT_97);
        assertThat(policy.assess("发票开具、送达、签收情况待核", ctx).targetCheckId())
                .isEqualTo(PendingCheckIds.INVOICE_AND_DELIVERY);
        assertThat(policy.assess("已付款银行流水与核销待补", ctx).targetCheckId())
                .isEqualTo(PendingCheckIds.PAID_AMOUNT_FLOW);
    }

    @Test
    void admitsNovelQualityIssue() {
        P03CandidateContext ctx = new P03CandidateContext(
                "请求支付合同款",
                List.of("[用户陈述] 请求支付合同款"),
                List.of(new EvidenceFact("CONTRACT", "合同约定质保期12个月", "合同", "c1", 1, "CONFIRMED")),
                List.of(),
                null,
                null,
                null,
                null);
        P03CandidateAdmission a = policy.assess("设备运行后出现未记载的结构性缺陷，需补充缺陷鉴定意见", ctx);
        assertThat(a.decision()).isEqualTo(P03CandidateAdmission.Decision.ADMIT);
        assertThat(a.topic()).isEqualTo(ContractEvidenceTopic.QUALITY_AND_WARRANTY);
    }

    @Test
    void doesNotDropDistinctContractFact() {
        String summary = "双方签订采购合同，总价100万，分四期付款。";
        P03CandidateContext ctx = new P03CandidateContext(
                summary,
                List.of("[用户陈述] " + summary),
                List.of(),
                List.of(),
                null,
                null,
                null,
                null);
        P03CandidateAdmission a = policy.assess("第二期进度款应于初验合格后15日内支付，目前是否到期待核", ctx);
        assertThat(a.decision()).isIn(
                P03CandidateAdmission.Decision.ADMIT, P03CandidateAdmission.Decision.MERGE_DETERMINISTIC);
        assertThat(a.reason()).isNotEqualTo("SYNC_SUMMARY_DUPLICATE");
    }

    @Test
    void dropsDisplayedFactDuplicate() {
        P03CandidateContext ctx = new P03CandidateContext(
                "摘要",
                List.of("[材料:合同] 3.3条款约定质保金在终验后支付"),
                List.of(),
                List.of(),
                null,
                null,
                null,
                null);
        P03CandidateAdmission a = policy.assess("3.3条款约定质保金在终验后支付", ctx);
        assertThat(a.decision()).isEqualTo(P03CandidateAdmission.Decision.DROP);
        assertThat(a.reason()).isEqualTo("DISPLAYED_FACT_DUPLICATE");
    }
}
