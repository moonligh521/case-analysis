package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.moonligh.caseanalysis.analysis.execution.ExecutionDigests;
import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.analysis.execution.PromptExecutionManifest;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 复用 PromptCatalog，在既有节点首次执行前冻结 hash/版本；重试复用。 */
@Component
public class PromptExecutionManifestResolver {

    private final CaseAnalysisPromptCatalog promptCatalog;
    private final CaseAnalysisModelCatalog modelCatalog;
    private final ExecutionObservabilityProperties properties;

    public PromptExecutionManifestResolver(
            CaseAnalysisPromptCatalog promptCatalog,
            CaseAnalysisModelCatalog modelCatalog,
            ExecutionObservabilityProperties properties) {
        this.promptCatalog = promptCatalog;
        this.modelCatalog = modelCatalog;
        this.properties = properties == null ? new ExecutionObservabilityProperties() : properties;
    }

    public PromptExecutionManifest resolve(String nodeCode, String causeCode, String causeName, List<String> overlays) {
        String p00 = promptCatalog == null ? "" : promptCatalog.systemPrompt("P00", causeCode, causeName);
        String node = promptCatalog == null ? "" : promptCatalog.systemPrompt(nodeCode, causeCode, causeName, overlays);
        String route = CaseAnalysisPromptCatalog.routeByCause(causeCode, causeName);
        String model = modelCatalog == null ? "deepseek-v4-flash-0731" : nvl(modelCatalog.currentModelName());
        String schemaHash = ExecutionDigests.sha256Hex(String.valueOf(
                com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisNodeContracts.outputSchema(nodeCode)));
        String p00Version = digestVersion("P00", p00);
        String nodeVersion = digestVersion(nodeCode, node);
        String modelPolicy = ExecutionDigests.sha256Hex(model + "|temp=0");
        String overlayKey = overlays == null ? "" : String.join(",", overlays);
        String hash = ExecutionDigests.sha256Hex(String.join("|", p00Version, nodeVersion, overlayKey, schemaHash, modelPolicy, route));
        return new PromptExecutionManifest(
                hash,
                nodeCode,
                p00Version,
                nodeVersion,
                overlays == null ? List.of() : List.copyOf(overlays),
                schemaHash,
                modelPolicy,
                ExecutionDigests.sha256Hex("mcp-allowlist"),
                route,
                model,
                Instant.now());
    }

    public boolean enforcementEnabled() {
        return properties.isManifestEnforcement();
    }

    private static String digestVersion(String nodeCode, String system) {
        String prefix = StringUtils.hasText(nodeCode) ? nodeCode : "NA";
        String digest = ExecutionDigests.sha256Hex(system);
        return digest == null ? prefix : prefix + ":" + digest.substring(0, 12);
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}
