package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class P11TransportFailureTest {

    @Test
    void matchesEmptyModelReturn() {
        assertTrue(P11TransportFailure.matches(
                new IllegalStateException("节点 P11 模型返回为空")));
    }

    @Test
    void matchesInvalidJsonAndSchemaMessages() {
        assertTrue(P11TransportFailure.matches(new IllegalStateException("节点 P11 不是合法 JSON")));
        assertTrue(P11TransportFailure.matches(new IllegalStateException("节点 P11 未通过 Schema")));
        assertTrue(P11TransportFailure.matches(new IllegalStateException("节点 P11 无法解析 JSON")));
        assertTrue(P11TransportFailure.matches(
                new IllegalStateException("节点 P11 出参 Schema 校验失败（$.passed）：缺少必填字段")));
        assertTrue(P11TransportFailure.matches(
                new IllegalStateException("节点 P11 出参 JSON 校验未通过：unknown")));
    }

    @Test
    void matchesWrappedCause() {
        assertTrue(P11TransportFailure.matches(
                new RuntimeException("quality guard failed",
                        new IllegalStateException("节点 P11 模型返回为空"))));
    }

    @Test
    void doesNotMatchCitationBlock() {
        assertFalse(P11TransportFailure.matches(
                new IllegalStateException("CITATION_UNRESOLVED")));
    }

    @Test
    void emptyThenRetryDoesNotFallback() {
        Exception empty = new IllegalStateException("节点 P11 模型返回为空");
        P11GuardAttempt.Decision first = P11GuardAttempt.onTransport(empty, 1);
        assertTrue(first.retry());
        assertFalse(first.fallback());
        assertFalse(first.resultFail());

        P11GuardAttempt.Outcome afterRetry = P11GuardAttempt.resolve(empty, null);
        assertEquals("MODEL_RETRY", afterRetry.mode());
        assertFalse(afterRetry.resultFail());
    }

    @Test
    void twoTransportFailuresFallbackWithoutResultFail() {
        Exception empty = new IllegalStateException("节点 P11 模型返回为空");
        P11GuardAttempt.Outcome outcome = P11GuardAttempt.resolve(empty, empty);
        assertEquals(P11GuardAttempt.FALLBACK_MODE, outcome.mode());
        assertFalse(outcome.resultFail());
        assertEquals(2, outcome.emptyResponses());
        assertNotNull(outcome.seed());
        assertEquals("AUDIT_UNAVAILABLE", outcome.seed().getIssueItems().get(0).getCode());
        P11GuardStatus.apply(outcome.seed());
        assertTrue(Boolean.TRUE.equals(outcome.seed().getPassed()));
        assertFalse("FAILED".equalsIgnoreCase(outcome.seed().getStatus()));
        assertFalse("BLOCKED".equalsIgnoreCase(outcome.seed().getStatus()));
    }

    @Test
    void anyModelRuntimeFailureFallsBackWithoutResultFailure() {
        P11GuardAttempt.Decision decision = P11GuardAttempt.onTransport(
                new IllegalStateException("CITATION_UNRESOLVED"), 1);
        assertFalse(decision.resultFail());
        assertTrue(decision.fallback());

        P11GuardAttempt.Outcome outcome = P11GuardAttempt.resolve(
                new IllegalStateException("CITATION_UNRESOLVED"));
        assertFalse(outcome.resultFail());
        assertEquals(P11GuardAttempt.FALLBACK_MODE, outcome.mode());
        assertEquals("AUDIT_UNAVAILABLE", outcome.seed().getIssueItems().get(0).getCode());
    }
}
