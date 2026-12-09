package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.infra.caseanalysis.execution.ExecutionQueryService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 执行事实调试查询。沿用现有鉴权；正文不在此接口返回。 */
@RestController
@RequestMapping("/legal-ai")
@RequiredArgsConstructor
public class CaseAnalysisObservabilityController {

    private final ExecutionQueryService executionQueryService;

    @GetMapping("/case-analysis/traces/{traceId}")
    public Map<String, Object> trace(@PathVariable String traceId) {
        return executionQueryService.trace(traceId);
    }

    @GetMapping("/case-analysis/runs/{runId}")
    public Map<String, Object> run(@PathVariable String runId) {
        return executionQueryService.run(runId);
    }

    @GetMapping("/case-analysis/runs/{runId}/spans")
    public List<Map<String, Object>> spans(@PathVariable String runId) {
        return executionQueryService.spans(runId);
    }

    @GetMapping("/case-analysis/runs/{runId}/quality")
    public Map<String, Object> quality(@PathVariable String runId) {
        return executionQueryService.quality(runId);
    }

    @GetMapping("/case-analysis/runs/{runId}/evidence")
    public Map<String, Object> evidence(@PathVariable String runId) {
        return executionQueryService.evidence(runId);
    }

    @GetMapping("/admin/case-analysis/observability/compare")
    public Map<String, Object> compare(
            @RequestParam String manifestA, @RequestParam String manifestB) {
        return executionQueryService.compare(manifestA, manifestB);
    }
}
