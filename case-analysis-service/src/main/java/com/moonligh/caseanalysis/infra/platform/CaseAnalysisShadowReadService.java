package com.moonligh.caseanalysis.infra.platform;

import com.moonligh.caseanalysis.infra.caseanalysis.execution.ExecutionQueryService;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.caseanalysis.infrastructure.runtime.LegalAiExecutionQueryService;
import com.moonligh.caseanalysis.infrastructure.runtime.PlatformExecutionProperties;
import com.moonligh.caseanalysis.infrastructure.runtime.PlatformGovernanceProperties;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 案情影子读：对比旧 legal_case_analysis_execution_* 与平台 legal_ai_*。
 * 差异只返回给运营，不改变 P11 / 业务返回值。默认主读仍为 LEGACY。
 */
@Service
public class CaseAnalysisShadowReadService {

    private final ExecutionQueryService legacy;
    private final LegalAiExecutionQueryService platform;
    private final PlatformExecutionProperties properties;
    private final PlatformGovernanceProperties governanceProperties;

    @Autowired
    public CaseAnalysisShadowReadService(
            ObjectProvider<ExecutionQueryService> legacy,
            ObjectProvider<LegalAiExecutionQueryService> platform,
            ObjectProvider<PlatformExecutionProperties> properties,
            ObjectProvider<PlatformGovernanceProperties> governanceProperties) {
        this(
                legacy == null ? null : legacy.getIfAvailable(),
                platform == null ? null : platform.getIfAvailable(),
                properties == null
                        ? new PlatformExecutionProperties()
                        : properties.getIfAvailable(PlatformExecutionProperties::new),
                governanceProperties == null
                        ? new PlatformGovernanceProperties()
                        : governanceProperties.getIfAvailable(PlatformGovernanceProperties::new));
    }

    CaseAnalysisShadowReadService(
            ExecutionQueryService legacy,
            LegalAiExecutionQueryService platform,
            PlatformExecutionProperties properties) {
        this(legacy, platform, properties, new PlatformGovernanceProperties());
    }

    CaseAnalysisShadowReadService(
            ExecutionQueryService legacy,
            LegalAiExecutionQueryService platform,
            PlatformExecutionProperties properties,
            PlatformGovernanceProperties governanceProperties) {
        this.legacy = legacy;
        this.platform = platform;
        this.properties = properties == null ? new PlatformExecutionProperties() : properties;
        this.governanceProperties =
                governanceProperties == null ? new PlatformGovernanceProperties() : governanceProperties;
    }

    public Map<String, Object> compareRun(String runId) {
        if (!properties.isShadowCompareEnabled()) {
            throw new IllegalStateException("platform shadow-compare 未开启");
        }
        if (!StringUtils.hasText(runId)) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runId", runId);
        out.put("primaryReadSource", properties.getPrimaryReadSource());

        Map<String, Object> legacyRun = null;
        String legacyError = null;
        try {
            legacyRun = legacy == null ? null : legacy.run(runId);
        } catch (RuntimeException ex) {
            legacyError = ex.getMessage();
        }

        Map<String, Object> platformRun = null;
        String platformError = null;
        try {
            platformRun = platform == null ? null : platform.findRun(runId).orElse(null);
        } catch (RuntimeException ex) {
            platformError = ex.getMessage();
        }

        out.put("legacy", legacyRun);
        out.put("platform", platformRun);
        out.put("legacyError", legacyError);
        out.put("platformError", platformError);
        out.put("match", match(legacyRun, platformRun));
        out.put("diffs", diffs(legacyRun, platformRun));
        return out;
    }

    /** 批量影子对比报表：汇总 match 率，供切读前稳定观察。 */
    public Map<String, Object> compareRuns(List<String> runIds) {
        if (!properties.isShadowCompareEnabled()) {
            throw new IllegalStateException("platform shadow-compare 未开启");
        }
        List<String> ids = runIds == null ? List.of() : runIds.stream().filter(StringUtils::hasText).distinct().toList();
        List<Map<String, Object>> results = new ArrayList<>();
        int matched = 0;
        int mismatched = 0;
        for (String runId : ids) {
            Map<String, Object> one = compareRun(runId);
            results.add(one);
            if (Boolean.TRUE.equals(one.get("match"))) {
                matched++;
            } else {
                mismatched++;
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", ids.size());
        summary.put("matched", matched);
        summary.put("mismatched", mismatched);
        summary.put("matchRate", ids.isEmpty() ? null : (double) matched / ids.size());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("primaryReadSource", properties.getPrimaryReadSource());
        out.put("summary", summary);
        out.put("results", results);
        return out;
    }

    /** 按聚合（通常=sessionId）拉平台 Run 列表，再逐条影子对比。 */
    public Map<String, Object> compareByAggregate(String tenantId, String aggregateId) {
        if (!StringUtils.hasText(aggregateId)) {
            throw new IllegalArgumentException("aggregateId 不能为空");
        }
        String tenant = StringUtils.hasText(tenantId) ? tenantId : "demo-tenant";
        List<Map<String, Object>> platformRuns =
                platform == null
                        ? List.of()
                        : platform.findByAggregate(tenant, AggregateTypes.CASE_ANALYSIS, aggregateId);
        List<String> runIds = platformRuns.stream()
                .map(row -> stringOf(row, "runId"))
                .filter(StringUtils::hasText)
                .toList();
        Map<String, Object> out = compareRuns(runIds);
        out.put("tenantId", tenant);
        out.put("aggregateType", AggregateTypes.CASE_ANALYSIS);
        out.put("aggregateId", aggregateId);
        out.put("platformRunCount", runIds.size());
        return out;
    }

    /**
     * 切读演练：不改配置，只报告当前主读源、影子开关、Bundle 闸门，并可附带批量对比。
     * 生产默认应保持 LEGACY，直至 matchRate 稳定。
     */
    public Map<String, Object> cutoverDrill(List<String> sampleRunIds) {
        Map<String, Object> out = new LinkedHashMap<>();
        String primary = properties.getPrimaryReadSource();
        boolean legacyPrimary = !properties.primaryIsPlatform();
        out.put("primaryReadSource", primary);
        out.put("legacyIsPrimary", legacyPrimary);
        out.put("shadowCompareEnabled", properties.isShadowCompareEnabled());
        out.put("requireBundleForRun", governanceProperties.isRequireBundleForRun());
        out.put(
                "recommendation",
                legacyPrimary
                        ? "KEEP_LEGACY_UNTIL_SHADOW_MATCH_STABLE"
                        : "PLATFORM_PRIMARY_ACTIVE_VERIFY_FALLBACK");
        if (sampleRunIds != null && !sampleRunIds.isEmpty()) {
            out.put("batchCompare", compareRuns(sampleRunIds));
        }
        return out;
    }

    public Map<String, Object> primaryRun(String runId) {
        if (properties.primaryIsPlatform()) {
            Optional<Map<String, Object>> platformRun =
                    platform == null ? Optional.empty() : platform.findRun(runId);
            if (platformRun.isPresent()) {
                Map<String, Object> out = new LinkedHashMap<>(platformRun.get());
                out.put("readSource", "PLATFORM");
                return out;
            }
            // 回退旧路径一个发布周期
            Map<String, Object> legacyRun = legacy == null ? Map.of() : legacy.run(runId);
            Map<String, Object> out = new LinkedHashMap<>(legacyRun);
            out.put("readSource", "LEGACY_FALLBACK");
            return out;
        }
        Map<String, Object> legacyRun = legacy == null ? Map.of() : legacy.run(runId);
        Map<String, Object> out = new LinkedHashMap<>(legacyRun);
        out.put("readSource", "LEGACY");
        return out;
    }

    static boolean match(Map<String, Object> legacyRun, Map<String, Object> platformRun) {
        if (legacyRun == null || platformRun == null) {
            return false;
        }
        return Objects.equals(statusOf(legacyRun), statusOf(platformRun))
                && Objects.equals(stringOf(legacyRun, "runId"), stringOf(platformRun, "runId"));
    }

    static List<String> diffs(Map<String, Object> legacyRun, Map<String, Object> platformRun) {
        if (legacyRun == null && platformRun == null) {
            return List.of("BOTH_MISSING");
        }
        if (legacyRun == null) {
            return List.of("LEGACY_MISSING");
        }
        if (platformRun == null) {
            return List.of("PLATFORM_MISSING");
        }
        ArrayList<String> diffs = new ArrayList<>();
        if (!Objects.equals(statusOf(legacyRun), statusOf(platformRun))) {
            diffs.add("STATUS:" + statusOf(legacyRun) + "!=" + statusOf(platformRun));
        }
        if (!Objects.equals(stringOf(legacyRun, "traceId"), stringOf(platformRun, "traceId"))) {
            // 旁路可能复用同一 runId，trace 允许不同；只提示
            diffs.add("TRACE_OPTIONAL_DIFF");
        }
        Integer legacySpans = intOf(legacyRun, "spanCount");
        Integer platformSpans = intOf(platformRun, "spanCount");
        if (legacySpans != null && platformSpans != null && !Objects.equals(legacySpans, platformSpans)) {
            diffs.add("SPAN_COUNT:" + legacySpans + "!=" + platformSpans);
        }
        String legacyBundle = stringOf(legacyRun, "releaseBundleId");
        String platformBundle = stringOf(platformRun, "releaseBundleId");
        if (StringUtils.hasText(platformBundle) && !Objects.equals(legacyBundle, platformBundle)) {
            if (!StringUtils.hasText(legacyBundle)) {
                diffs.add("RELEASE_BUNDLE_PLATFORM_ONLY:" + platformBundle);
            } else {
                diffs.add("RELEASE_BUNDLE_ID:" + legacyBundle + "!=" + platformBundle);
            }
        }
        String legacyStage = firstPresent(legacyRun, "stageCode", "nodeCode");
        String platformStage = firstPresent(platformRun, "stageCode", "nodeCode");
        if (StringUtils.hasText(legacyStage)
                && StringUtils.hasText(platformStage)
                && !normalizeStage(legacyStage).equals(normalizeStage(platformStage))) {
            diffs.add("STAGE:" + legacyStage + "!=" + platformStage);
        }
        return diffs;
    }

    private static String statusOf(Map<String, Object> row) {
        Object status = row.get("status");
        return status == null ? null : String.valueOf(status);
    }

    private static String stringOf(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static Integer intOf(Map<String, Object> row, String key) {
        Object value = row.get(key);
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String firstPresent(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            String value = stringOf(row, key);
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private static String normalizeStage(String stage) {
        String s = stage.trim().toUpperCase();
        if (s.startsWith("ANALYSIS_")) {
            return s;
        }
        if (s.matches("P\\d{2}")) {
            return "ANALYSIS_" + s;
        }
        return s;
    }
}
