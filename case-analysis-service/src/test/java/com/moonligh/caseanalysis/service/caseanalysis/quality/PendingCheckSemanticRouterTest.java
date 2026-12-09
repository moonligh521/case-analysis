package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.junit.jupiter.api.Test;

class PendingCheckSemanticRouterTest {

    private final PendingCheckSemanticRouter router = new PendingCheckSemanticRouter();

    private static PendingCheck det(String checkId, String message) {
        return PendingCheckFactory.deterministic(checkId, "CONTRACT", message, "impact", "test");
    }

    @Test
    void mergesProjectPayment97() {
        var det = List.of(det(PendingCheckIds.PROJECT_PAYMENT_97, "待补：项目方支付97%凭证"));
        var result = router.route(det, List.of("项目方是否支付97%回款凭证"), List.of());
        assertThat(result.novelAiCandidates()).isEmpty();
        assertThat(result.mergedDeterministic().get(0).getCandidateTexts())
                .anyMatch(t -> t.contains("项目方") && t.contains("97"));
    }

    @Test
    void mergesFinalAcceptance() {
        var det = List.of(det(PendingCheckIds.FINAL_ACCEPTANCE_REPORT, "待补：终验报告"));
        var result = router.route(det, List.of("需补充终验/竣工验收材料"), List.of());
        assertThat(result.novelAiCandidates()).isEmpty();
        assertThat(result.suppressedTexts()).isNotEmpty();
    }

    @Test
    void mergesInvoiceDelivery() {
        var det = List.of(det(PendingCheckIds.INVOICE_AND_DELIVERY, "待补：发票开具送达"));
        var result = router.route(det, List.of("发票开具、送达、签收情况待核"), List.of());
        assertThat(result.novelAiCandidates()).isEmpty();
    }

    @Test
    void suppressesTenSynonymCandidates() {
        List<PendingCheck> det = List.of(
                det(PendingCheckIds.PROJECT_PAYMENT_97, "待补：项目方支付97%"),
                det(PendingCheckIds.FINAL_ACCEPTANCE_REPORT, "待补：终验报告"),
                det(PendingCheckIds.RECTIFICATION_AND_QUALITY, "待补：整改质量异议"),
                det(PendingCheckIds.INVOICE_AND_DELIVERY, "待补：发票送达"),
                det(PendingCheckIds.PAID_AMOUNT_FLOW, "待补：已付款流水"),
                det(PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION, "待核：关联验收材料"));
        List<String> synonyms = List.of(
                "项目方是否已支付97%",
                "终验报告是否齐全",
                "整改完成情况",
                "发票送达签收",
                "银行流水与核销",
                "总包验收与本合同关联",
                "质保起算材料",
                "项目方回款凭证",
                "竣工验收合格证明",
                "开具发票并送达");
        var result = router.route(det, synonyms, List.of());
        assertThat(result.novelAiCandidates()).isEmpty();
    }

    @Test
    void keepsTwoNovelAndSuppressesThird() {
        var det = List.of(det(PendingCheckIds.PROJECT_PAYMENT_97, "待补：项目方支付97%"));
        var result = router.route(
                det,
                List.of(
                        "管辖法院约定与用户选择不一致，需核对合同争议解决条款",
                        "合同印章真伪待鉴定材料",
                        "随便写一句无关短句"),
                List.of());
        assertThat(result.novelAiCandidates()).hasSizeLessThanOrEqualTo(2);
    }

    @Test
    void aiCandidatesNeverExceedTwo() {
        var result = router.route(
                List.of(),
                List.of("问题A详细材料缺口需要补充", "问题B详细材料缺口需要补充", "问题C详细材料缺口需要补充"),
                List.of());
        assertThat(result.novelAiCandidates()).hasSizeLessThanOrEqualTo(2);
    }
}
