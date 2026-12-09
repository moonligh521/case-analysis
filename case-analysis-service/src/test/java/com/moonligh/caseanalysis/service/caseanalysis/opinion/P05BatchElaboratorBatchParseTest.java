package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class P05BatchElaboratorBatchParseTest {

    private CaseAnalysisLlmRunner llmRunner;
    private CaseAnalysisLlmJsonGate jsonGate;
    private P05OutputValidator validator;
    private P05AnalysisPacketBuilder packetBuilder;
    private P05ModelPolicy modelPolicy;
    private P05BatchElaborator elaborator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        llmRunner = mock(CaseAnalysisLlmRunner.class);
        jsonGate = mock(CaseAnalysisLlmJsonGate.class);
        validator = mock(P05OutputValidator.class);
        packetBuilder = mock(P05AnalysisPacketBuilder.class);
        modelPolicy = mock(P05ModelPolicy.class);
        when(modelPolicy.isPacketBuilderEnabled()).thenReturn(true);
        when(validator.validateAndRepair(anyList(), anyList(), any())).thenAnswer(inv -> inv.getArgument(0));
        elaborator = new P05BatchElaborator(
                llmRunner, jsonGate, objectMapper, validator, packetBuilder, modelPolicy);
    }

    @Test
    void parsesEachBatchAgainstBatchCandidatesOnly() throws Exception {
        CaseDisputeItem a = item("PAYMENT_CONDITION");
        CaseDisputeItem b = item("ACCEPTANCE");
        List<CaseDisputeItem> candidates = List.of(a, b);
        when(packetBuilder.buildBatches(any(), any(), eq(candidates), eq(modelPolicy)))
                .thenReturn(List.of(
                        List.of(packet("PAYMENT_CONDITION")),
                        List.of(packet("ACCEPTANCE"))));

        AtomicInteger call = new AtomicInteger();
        when(llmRunner.call(anyString(), any(), any(), anyString(), anyList()))
                .thenAnswer(inv -> "raw-" + call.incrementAndGet());
        when(jsonGate.parseAndValidate(anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    String raw = inv.getArgument(1);
                    if (raw.contains("1")) {
                        return """
                                {"disputes":[{"issueId":"PAYMENT_CONDITION","elaboration":"付款争点","authorityRefs":[]}]}
                                """;
                    }
                    return """
                            {"disputes":[{"issueId":"ACCEPTANCE","elaboration":"验收争点","authorityRefs":[]}]}
                            """;
                });

        List<CaseDisputeItem> out = elaborator.elaborate(
                null, null, candidates, "C", "买卖合同纠纷", List.of(), "s1");

        assertThat(out).hasSize(2);
        assertThat(out.get(0).getElaboration()).contains("付款");
        assertThat(out.get(1).getElaboration()).contains("验收");
    }

    @Test
    void modelFailureDoesNotReturnTemplateAsSuccess() throws Exception {
        CaseDisputeItem a = item("PAYMENT_CONDITION");
        when(packetBuilder.buildBatches(any(), any(), anyList(), eq(modelPolicy)))
                .thenReturn(List.of(List.of(packet("PAYMENT_CONDITION"))));
        when(llmRunner.call(anyString(), any(), any(), anyString(), anyList()))
                .thenThrow(new IllegalStateException("llm down"));

        assertThatThrownBy(() -> elaborator.elaborate(
                        mock(ContractIssueProfile.class),
                        mock(LegalResearchSnapshot.class),
                        List.of(a),
                        "C",
                        "买卖合同纠纷",
                        List.of(),
                        "s1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("P05");
    }

    @Test
    void formatRepairPassesModelRawNotExceptionMessage() throws Exception {
        CaseDisputeItem a = item("PAYMENT_CONDITION");
        when(packetBuilder.buildBatches(any(), any(), anyList(), eq(modelPolicy)))
                .thenReturn(List.of(List.of(packet("PAYMENT_CONDITION"))));

        String brokenRaw = "{\"disputes\":[{\"issueId\":\"PAYMENT_CONDITION\",\"elaboration\":\"半截";
        String fixedJson =
                "{\"disputes\":[{\"issueId\":\"PAYMENT_CONDITION\",\"elaboration\":\"修复后\",\"authorityRefs\":[]}]}";

        AtomicInteger call = new AtomicInteger();
        when(llmRunner.call(anyString(), any(), any(), anyString(), anyList()))
                .thenAnswer(inv -> {
                    int n = call.incrementAndGet();
                    if (n == 1) {
                        return brokenRaw;
                    }
                    String payload = inv.getArgument(3);
                    assertThat(payload).contains("半截");
                    assertThat(payload).contains("\"raw\"");
                    assertThat(payload).doesNotContain("校验未通过");
                    assertThat(payload).doesNotContain("Unexpected end");
                    return fixedJson;
                });
        when(jsonGate.parseAndValidate(anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    String raw = inv.getArgument(1);
                    if (raw.equals(brokenRaw)) {
                        throw new IllegalStateException("节点 P05 出参 JSON 校验未通过：Unexpected end");
                    }
                    return raw;
                });

        List<CaseDisputeItem> out = elaborator.elaborate(
                null, null, List.of(a), "C", "买卖合同纠纷", List.of(), "s1");
        assertThat(out).hasSize(1);
        assertThat(out.get(0).getElaboration()).contains("修复后");
    }

    private static CaseDisputeItem item(String id) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(id);
        d.setTitle(id);
        return d;
    }

    private static P05IssuePacket packet(String id) {
        return new P05IssuePacket(id, id, "", List.of(), List.of(), List.of(), List.of(), null);
    }
}
