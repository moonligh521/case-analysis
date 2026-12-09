package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SuggestedClaim;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimSourceValidatorTest {

    private final ClaimSourceValidator validator = new ClaimSourceValidator();

    @Test
    void userDebtClaimEntersClaims() {
        var result = validator.validateStrings(
                List.of("请求支付欠付合同款"),
                "原告请求被告支付欠付合同货款",
                List.of());
        assertThat(result.claims()).anyMatch(c -> c.contains("欠付合同款"));
        assertThat(result.suggestedClaims()).isEmpty();
    }

    @Test
    void interestWithoutUserMentionBecomesSuggestion() {
        var result = validator.validateStrings(
                List.of("请求支付欠付合同款", "主张逾期付款利息/资金占用损失", "诉讼费由被告承担"),
                "原告请求被告支付欠付合同货款",
                List.of());
        assertThat(result.claims()).noneMatch(c -> c.contains("利息") || c.contains("诉讼费"));
        assertThat(result.suggestedClaims())
                .extracting(SuggestedClaim::getText)
                .anyMatch(t -> t.contains("利息"));
    }

    @Test
    void userMentionedInterestCanEnterClaims() {
        var result = validator.validateStrings(
                List.of("请求支付利息", "请求被告承担诉讼费"),
                "原告请求支付欠款并主张利息、诉讼费",
                List.of());
        assertThat(result.claims()).anyMatch(c -> c.contains("利息"));
        assertThat(result.claims()).anyMatch(c -> c.contains("诉讼费"));
    }

    @Test
    void mismatchedAmountBecomesSuggestion() {
        var result = validator.validate(
                List.of(new ClaimSourceValidator.ModelClaim("请求支付货款人民币500万元", "USER_ASSERTION")),
                "原告请求支付欠款80万元",
                List.of());
        assertThat(result.claims()).isEmpty();
        assertThat(result.suggestedClaims()).isNotEmpty();
    }
}
