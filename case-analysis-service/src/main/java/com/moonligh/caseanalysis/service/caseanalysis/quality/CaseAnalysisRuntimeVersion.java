package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 运行版本快照：部署/会话/导出三处同源，防止结果52式「旧 jar 假验收」。
 */
@Component
public class CaseAnalysisRuntimeVersion {

    public static final String FEATURE_P01_P02_QUALITY = "P01_P02_QUALITY";
    public static final String FEATURE_RESULT_SEMANTIC_QUALITY = "RESULT_SEMANTIC_QUALITY";
    public static final String FEATURE_P03_READINESS_GATE = "P03_READINESS_GATE";

    private final QualityEnforcementProperties enforcementProperties;

    @Value("${legal-ai.build.revision:unknown}")
    private String buildRevision;

    @Value("${legal-ai.build.time:}")
    private String buildTime;

    @Value("${legal-ai.quality.rule-version:2026.09.08}")
    private String qualityRuleVersion;

    public CaseAnalysisRuntimeVersion(QualityEnforcementProperties enforcementProperties) {
        this.enforcementProperties = enforcementProperties;
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("buildRevision", StringUtilsOr(buildRevision, "unknown"));
        m.put("buildTime", StringUtilsOr(buildTime, Instant.now().toString()));
        m.put("qualityRuleVersion", StringUtilsOr(qualityRuleVersion, "2026.09.08"));
        m.put(
                "qualityEnforcementMode",
                enforcementProperties == null || enforcementProperties.mode() == null
                        ? "BLOCK"
                        : enforcementProperties.mode().name());
        m.put(
                "enabledFeatures",
                List.of(FEATURE_P01_P02_QUALITY, FEATURE_RESULT_SEMANTIC_QUALITY, FEATURE_P03_READINESS_GATE));
        m.put(FEATURE_P01_P02_QUALITY, true);
        m.put(FEATURE_RESULT_SEMANTIC_QUALITY, true);
        m.put(FEATURE_P03_READINESS_GATE, true);
        return m;
    }

    private static String StringUtilsOr(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v.trim();
    }
}
