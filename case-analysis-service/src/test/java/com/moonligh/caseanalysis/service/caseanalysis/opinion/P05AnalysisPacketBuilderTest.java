package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ContractIssueRuleCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalAuthorityCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshotFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.EvidenceStatus;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.FactAnchor;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.PaymentConditionProfile;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class P05AnalysisPacketBuilderTest {

    private P05AnalysisPacketBuilder builder;
    private LegalResearchSnapshotFactory snapshotFactory;
    private P05ModelPolicy policy;

    @BeforeEach
    void setUp() {
        builder = new P05AnalysisPacketBuilder();
        ObjectMapper om = new ObjectMapper();
        LegalAuthorityCatalog authorityCatalog = new LegalAuthorityCatalog(om);
        authorityCatalog.load();
        ContractIssueRuleCatalog ruleCatalog = new ContractIssueRuleCatalog(om);
        ruleCatalog.load();
        snapshotFactory = new LegalResearchSnapshotFactory(ruleCatalog, authorityCatalog);
        policy = new P05ModelPolicy();
        policy.setMaxInputHanzi(800);
        policy.setMaxBatches(2);
    }

    @Test
    void doesNotDumpAllFactAnchorsIntoEveryIssue() {
        ContractIssueProfile profile = new ContractIssueProfile(
                "p1",
                "GENERAL_CONTRACT",
                Set.of(ContractIssueType.PRICE_PAYMENT_DUE, ContractIssueType.DELIVERY_ACCEPTANCE),
                List.of(new PaymentConditionProfile("1", "30%", "预付", EvidenceStatus.UNPROVEN, EvidenceStatus.UNPROVEN)),
                Set.of(EvidenceStatus.UNPROVEN),
                Set.of("CHK-A", "CHK-B"),
                List.of(
                        new FactAnchor("f1", "付款条款", "PAYMENT", "合同", 3),
                        new FactAnchor("f2", "到货验收", "ACCEPTANCE", "验收单", 1),
                        new FactAnchor("f3", "无关锚点", "OTHER", "x", 9),
                        new FactAnchor("f4", "又一付款", "PAYMENT", "合同", 4),
                        new FactAnchor("f5", "再一付款", "PAYMENT", "合同", 5)),
                false);
        LegalResearchSnapshot snapshot = snapshotFactory.create("s", "o1", profile);
        CaseDisputeItem pay = new CaseDisputeItem();
        pay.setId("D-PRICE_PAYMENT_DUE-abc");
        pay.setTitle("付款");
        pay.setFactBasis("期次摘要");
        P05IssuePacket packet = builder.buildOne(profile, snapshot, pay);
        assertThat(packet.factBasis()).doesNotContain("f3");
        long anchorMarks = packet.factBasis().chars().filter(ch -> ch == '@').count();
        assertThat(anchorMarks).isLessThanOrEqualTo(3);
        assertThat(packet.paymentConditions()).isNotEmpty();
        assertThat(packet.authority()).isNotEmpty();
    }

    @Test
    void splitsWhenOverHanziCap() {
        ContractIssueProfile profile = new ContractIssueProfile(
                "p2",
                "GENERAL_CONTRACT",
                Set.of(ContractIssueType.PRICE_PAYMENT_DUE, ContractIssueType.DELIVERY_ACCEPTANCE,
                        ContractIssueType.WARRANTY_RETENTION, ContractIssueType.THIRD_PARTY_PAYMENT_CONDITION),
                List.of(),
                Set.of(),
                Set.of(),
                List.of(),
                false);
        LegalResearchSnapshot snapshot = snapshotFactory.create("s", "o1", profile);
        List<CaseDisputeItem> candidates = profile.issueTypes().stream().map(t -> {
            CaseDisputeItem d = new CaseDisputeItem();
            d.setId("D-" + t.name() + "-x");
            d.setTitle("很长标题".repeat(40));
            d.setFactBasis("很长事实".repeat(80));
            return d;
        }).toList();
        List<List<P05IssuePacket>> batches = builder.buildBatches(profile, snapshot, candidates, policy);
        assertThat(batches.size()).isBetween(1, 2);
        assertThat(batches.stream().mapToInt(List::size).sum()).isEqualTo(candidates.size());
    }
}
