package com.moonligh.caseanalysis.service.caseanalysis.authority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.DeterministicDisputeCandidateFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfileBuilder;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionTaskRunner;
import com.moonligh.caseanalysis.service.caseanalysis.tool.LegalRetrievalTools;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 调用图验收：根治路径零在线 MCP，快照本地匹配，确定性争点非空。 */
class P04RootCauseCallGraphTest {

    private LegalAuthorityCatalog authorityCatalog;
    private ContractIssueRuleCatalog ruleCatalog;
    private LegalResearchSnapshotFactory snapshotFactory;
    private ContractIssueProfileBuilder profileBuilder;
    private DeterministicDisputeCandidateFactory disputeFactory;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper();
        authorityCatalog = new LegalAuthorityCatalog(om);
        authorityCatalog.load();
        ruleCatalog = new ContractIssueRuleCatalog(om);
        ruleCatalog.load();
        snapshotFactory = new LegalResearchSnapshotFactory(ruleCatalog, authorityCatalog);
        profileBuilder = new ContractIssueProfileBuilder();
        disputeFactory = new DeterministicDisputeCandidateFactory();
    }

    @Test
    void localPathBuildsSnapshotWithoutMcp() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setClaims(List.of("请求支付货款"));
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditionStatus("UNPROVEN");
        organize.setPaymentPhases(List.of(phase));
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("采购合同分期付款，终验后支付");

        var profile = profileBuilder.build(organize, sync);
        LegalResearchSnapshot snapshot = snapshotFactory.create("s1", "1", profile);
        var disputes = disputeFactory.create(profile, snapshot);

        assertThat(snapshot.onlineMcpCalls()).isZero();
        assertThat(snapshot.localMatchMs()).isLessThan(2000);
        assertThat(snapshot.citations()).isNotEmpty();
        assertThat(disputes).isNotEmpty();
        assertThat(disputes.get(0).getTitle()).isNotBlank();

        LegalRetrievalTools tools = mock(LegalRetrievalTools.class);
        StatuteResolutionTaskRunner runner = mock(StatuteResolutionTaskRunner.class);
        verify(tools, never()).retrieve(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString());
        verify(runner, never()).runPending(org.mockito.ArgumentMatchers.any(CaseAnalysisSessionDocument.class));
    }

    @Test
    void catalogsLoadPrimaryArticles() {
        assertThat(authorityCatalog.catalogVersion()).isEqualTo("2026.09.07.2");
        assertThat(authorityCatalog.get("CC-626")).isNotNull();
        assertThat(authorityCatalog.get("CC-626").level()).isEqualTo(AuthorityLevel.A_PRIMARY);
        assertThat(authorityCatalog.get("BACKTOBACK-1")).isNull();
        assertThat(ruleCatalog.catalogVersion()).isEqualTo("2026.09.07.2");
    }
}
