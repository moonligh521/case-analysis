package com.moonligh.caseanalysis.controller.platform;

import com.moonligh.caseanalysis.infra.platform.CaseAnalysisShadowReadService;
import com.moonligh.caseanalysis.infrastructure.runtime.LegalAiExecutionQueryService;
import com.moonligh.caseanalysis.infrastructure.runtime.LegalAiOpsMetricsService;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台统一读路径与运营看板。正文 / aggregate_id 不作为指标标签。
 */
@RestController
@RequestMapping("/legal-ai/admin/platform")
@RequiredArgsConstructor
public class LegalAiPlatformAdminController {

    private final LegalAiExecutionQueryService executionQueryService;
    private final LegalAiOpsMetricsService opsMetricsService;
    private final CaseAnalysisShadowReadService shadowReadService;

    @GetMapping("/execution/runs/{runId}")
    public Map<String, Object> run(@PathVariable String runId) {
        return executionQueryService.runDetail(runId);
    }

    @GetMapping("/execution/aggregates/{aggregateType}/{aggregateId}")
    public List<Map<String, Object>> byAggregate(
            @PathVariable String aggregateType,
            @PathVariable String aggregateId,
            @RequestParam(defaultValue = "demo-tenant") String tenantId) {
        return executionQueryService.findByAggregate(tenantId, aggregateType, aggregateId);
    }

    @GetMapping("/ops/dashboard")
    public Map<String, Object> dashboard(@RequestParam(defaultValue = "demo-tenant") String tenantId) {
        return opsMetricsService.dashboard(tenantId);
    }

    @GetMapping("/shadow/case-analysis/runs/{runId}")
    public Map<String, Object> shadowCompare(@PathVariable String runId) {
        return shadowReadService.compareRun(runId);
    }

    @GetMapping("/shadow/case-analysis/report")
    public Map<String, Object> shadowReport(
            @RequestParam(required = false) String runIds,
            @RequestParam(required = false) String aggregateId,
            @RequestParam(defaultValue = "demo-tenant") String tenantId) {
        if (StringUtils.hasText(aggregateId)) {
            return shadowReadService.compareByAggregate(tenantId, aggregateId);
        }
        return shadowReadService.compareRuns(splitIds(runIds));
    }

    @GetMapping("/shadow/case-analysis/cutover-drill")
    public Map<String, Object> cutoverDrill(@RequestParam(required = false) String runIds) {
        return shadowReadService.cutoverDrill(splitIds(runIds));
    }

    @GetMapping("/case-analysis/runs/{runId}")
    public Map<String, Object> primaryCaseRun(@PathVariable String runId) {
        return shadowReadService.primaryRun(runId);
    }

    private static List<String> splitIds(String runIds) {
        if (!StringUtils.hasText(runIds)) {
            return List.of();
        }
        return Arrays.stream(runIds.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }
}
