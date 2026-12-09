package com.moonligh.caseanalysis.service.caseanalysis.dispute.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckFactory;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckIds;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractIssueProfileBuilderTest {

    private final ContractIssueProfileBuilder builder = new ContractIssueProfileBuilder();

    @Test
    void buildsPaymentAndThirdPartyIssuesFromLedgerAndPending() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setClaims(List.of("请求支付货款"));
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.3");
        phase.setAmount("1016962.1");
        phase.setConditionStatus("UNPROVEN");
        phase.setClaimStatus("CLAIMED");
        organize.setPaymentPhases(List.of(phase));
        PendingCheck pending = PendingCheckFactory.deterministic(
                PendingCheckIds.PROJECT_PAYMENT_97, "CONTRACT", "待补项目方97%", "impact", "test");
        organize.setPendingCheckItems(List.of(pending));
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("采购合同约定项目方支付97%后付款");

        ContractIssueProfile profile = builder.build(organize, sync);
        assertThat(profile.issueTypes()).contains(
                ContractIssueType.PRICE_PAYMENT_DUE, ContractIssueType.THIRD_PARTY_PAYMENT_CONDITION);
        assertThat(profile.paymentConditions()).isNotEmpty();
        assertThat(profile.paymentConditions().get(0).conditionStatus()).isEqualTo(EvidenceStatus.UNPROVEN);
        assertThat(profile.specialResearchRequired()).isFalse();
    }

    @Test
    void debtAloneDoesNotForceDefaultNotice() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setClaims(List.of("请求支付欠款"));
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("对方尚欠合同款");
        ContractIssueProfile profile = builder.build(organize, sync);
        assertThat(profile.issueTypes()).doesNotContain(ContractIssueType.DEFAULT_NOTICE);
    }
}
