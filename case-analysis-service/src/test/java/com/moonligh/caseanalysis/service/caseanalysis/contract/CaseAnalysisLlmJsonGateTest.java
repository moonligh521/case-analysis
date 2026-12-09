package com.moonligh.caseanalysis.service.caseanalysis.contract;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisLlmJsonGateTest {

    private CaseAnalysisLlmJsonGate gate;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new ObjectMapper();
        gate = new CaseAnalysisLlmJsonGate(mapper, new CaseAnalysisSchemaValidator(mapper));
    }

    @Test
    void parseAndValidateRepairsBrokenFactsJson() throws Exception {
        String broken = "{\"plaintiffs\":[\"甲\"],\"defendants\":[\"乙\"],\"thirdParties\":[],"
                + "\"causeOfAction\":\"买卖\",\"causeCode\":\"x\",\"causeId\":1,\"causeFullPath\":\"\","
                + "\"facts\":[\"[文件]于\"3.1条后续\")],\"claims\":[\"还欠款\"],\"pendingChecks\":[]}";

        String json = gate.parseAndValidate("P03", broken, CaseAnalysisNodeContracts.outputSchema("P03"), j -> j);

        assertDoesNotThrow(() -> mapper.readTree(json));
        assertTrue(json.contains("3.1条"));
    }

    @Test
    void callUntilValidJsonRetriesLlmUntilPass() throws Exception {
        String ok = "{\"plaintiffs\":[\"甲\"],\"defendants\":[\"乙\"],\"thirdParties\":[],"
                + "\"causeOfAction\":\"买卖\",\"causeCode\":\"x\",\"causeId\":1,\"causeFullPath\":\"\","
                + "\"facts\":[\"事实一\"],\"claims\":[\"请求一\"],\"pendingChecks\":[]}";
        int[] calls = {0};
        String result = gate.callUntilValidJson(
                "P03",
                "payload",
                CaseAnalysisNodeContracts.outputSchema("P03"),
                j -> j,
                2,
                payload -> {
                    calls[0]++;
                    return calls[0] == 1 ? "not json at all" : ok;
                });
        assertEquals(2, calls[0]);
        assertTrue(result.contains("事实一"));
    }

    @Test
    void callUntilValidJsonThrowsAfterMaxAttempts() {
        assertThrows(IllegalStateException.class, () -> gate.callUntilValidJson(
                "P03",
                "payload",
                CaseAnalysisNodeContracts.outputSchema("P03"),
                j -> j,
                2,
                payload -> "still not json"));
    }
}
