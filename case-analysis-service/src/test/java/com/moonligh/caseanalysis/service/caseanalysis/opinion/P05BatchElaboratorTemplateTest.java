package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ContractIssueRuleCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalAuthorityCatalog;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshotFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.DeterministicDisputeCandidateFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfileBuilder;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.EvidenceStatus;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class P05BatchElaboratorTemplateTest {

    private LegalResearchSnapshotFactory snapshotFactory;
    private ContractIssueProfileBuilder profileBuilder;
    private DeterministicDisputeCandidateFactory disputeFactory;
    private P05OutputValidator validator;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper();
        LegalAuthorityCatalog authorityCatalog = new LegalAuthorityCatalog(om);
        authorityCatalog.load();
        ContractIssueRuleCatalog ruleCatalog = new ContractIssueRuleCatalog(om);
        ruleCatalog.load();
        snapshotFactory = new LegalResearchSnapshotFactory(ruleCatalog, authorityCatalog);
        profileBuilder = new ContractIssueProfileBuilder();
        disputeFactory = new DeterministicDisputeCandidateFactory();
        validator = new P05OutputValidator();
    }

    @Test
    void templateDoesNotTreatUnprovenPaymentAsDue() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        ContractPaymentPhase advance = phase("预付", "UNPROVEN");
        ContractPaymentPhase arrival = phase("到货初验", "UNPROVEN");
        ContractPaymentPhase finalPay = phase("终验", "UNPROVEN");
        ContractPaymentPhase warranty = phase("质保", "UNPROVEN");
        organize.setPaymentPhases(List.of(advance, arrival, finalPay, warranty));

        ContractIssueProfile profile = profileBuilder.build(organize, null);
        assertThat(profile.paymentConditions())
                .allMatch(p -> p.conditionStatus() == EvidenceStatus.UNPROVEN);

        LegalResearchSnapshot snapshot = snapshotFactory.create("s1", "1", profile);
        List<CaseDisputeItem> candidates = disputeFactory.create(profile, snapshot);
        List<CaseDisputeItem> out = P05BatchElaborator.templateElaborate(profile, snapshot, candidates);
        out = validator.validateAndRepair(out, snapshot);

        assertThat(out).isNotEmpty();
        for (CaseDisputeItem d : out) {
            String text = d.getElaboration() == null ? "" : d.getElaboration();
            assertThat(text).doesNotContain("付款条件已成就");
            assertThat(text).containsAnyOf("未证明", "补证", "待核", "审慎");
        }
    }

    private static ContractPaymentPhase phase(String name, String conditionStatus) {
        ContractPaymentPhase p = new ContractPaymentPhase();
        p.setPhase(name);
        p.setConditionStatus(conditionStatus);
        return p;
    }
}
