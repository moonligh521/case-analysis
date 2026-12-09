package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import java.time.Instant;
import org.springframework.util.StringUtils;

/**
 * 把案情业务 action / 节点映射为平台 ExecutionContext。不调度 next-step，不发布成果。
 */
public final class CaseAnalysisExecutionBridge {

    private CaseAnalysisExecutionBridge() {}

    public static void ensureStageCodes() {
        StageCodeRegistry.register("ANALYSIS_RUN");
        StageCodeRegistry.register("ANALYSIS_SPAN");
        StageCodeRegistry.register("ANALYSIS_STEP1");
        StageCodeRegistry.register("ANALYSIS_STEP2");
        StageCodeRegistry.register("ANALYSIS_STEP3");
        for (int i = 0; i <= 11; i++) {
            StageCodeRegistry.register("ANALYSIS_P" + String.format("%02d", i));
        }
        StageCodeRegistry.register("ANALYSIS_QUERY_PLAN");
    }

    public static String stageFor(String action, String nodeCode) {
        ensureStageCodes();
        if (StringUtils.hasText(nodeCode)) {
            String node = nodeCode.trim().toUpperCase();
            if (node.startsWith("ANALYSIS_")) {
                return node;
            }
            if (node.equals("QUERY_PLAN")) {
                return "ANALYSIS_QUERY_PLAN";
            }
            if (node.matches("P\\d{2}")) {
                return "ANALYSIS_" + node;
            }
            if (node.matches("P\\d")) {
                return "ANALYSIS_P0" + node.substring(1);
            }
        }
        if (!StringUtils.hasText(action)) {
            return "ANALYSIS_RUN";
        }
        return switch (action.trim().toUpperCase()) {
            case "STEP1_NEXT" -> "ANALYSIS_P03";
            case "STEP2_NEXT" -> "ANALYSIS_P04";
            case "STEP3_NEXT" -> "ANALYSIS_P06";
            default -> "ANALYSIS_RUN";
        };
    }

    public static ExecutionContext context(ExecutionTraceScope.Handle handle, Instant deadlineAt, String bundleId) {
        ensureStageCodes();
        if (handle == null || !StringUtils.hasText(handle.runId()) || !StringUtils.hasText(handle.traceId())) {
            throw new IllegalArgumentException("ExecutionContext requires frozen runId and traceId");
        }
        String tenant = StringUtils.hasText(handle.tenantId()) ? handle.tenantId() : "demo-tenant";
        String sessionId = StringUtils.hasText(handle.sessionId()) ? handle.sessionId() : handle.runId();
        String frozenBundle = StringUtils.hasText(bundleId) ? bundleId : handle.releaseBundleId();
        return new ExecutionContext(
                new AggregateRef(AggregateTypes.CASE_ANALYSIS, sessionId, tenant, handle.ownerId()),
                handle.runId(),
                handle.traceId(),
                null,
                stageFor(handle.action(), handle.nodeCode()),
                frozenBundle,
                deadlineAt,
                StringUtils.hasText(handle.actionId()) ? handle.actionId() : handle.runId());
    }

    /** 仅本地测试夹具。生产路径必须从 next-step claim 冻结的 Handle 构造。 */
    public static ExecutionContext testFixtureContext(String sessionId, String stageCode) {
        ensureStageCodes();
        String stage = stageFor(null, stageCode);
        return new ExecutionContext(
                new AggregateRef(AggregateTypes.CASE_ANALYSIS, sessionId, "test-tenant", "test-owner"),
                "test-run-" + sessionId,
                "test-trace-" + sessionId,
                null,
                stage,
                null,
                null,
                "test-action-" + sessionId);
    }
}
