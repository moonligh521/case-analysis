package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.consult.framework.runtime.contract.ArtifactClassification;
import com.moonligh.consult.framework.runtime.execution.ArtifactReceipt;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.PayloadDigest;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/** 领域工件保存后旁路写入平台 Artifact。失败不改变 P11。 */
@Log4j2
public final class CaseAnalysisArtifactPlatformAdapter {

    private final ExecutionTracePort port;
    private final boolean writeEnabled;

    public CaseAnalysisArtifactPlatformAdapter(ExecutionTracePort port, boolean writeEnabled) {
        this.port = port;
        this.writeEnabled = writeEnabled && port != null;
    }

    public void record(String runId, String kind, String objectRef, String payload) {
        if (!writeEnabled || !StringUtils.hasText(runId) || !StringUtils.hasText(kind)) {
            return;
        }
        try {
            port.recordArtifact(
                    null,
                    new ArtifactReceipt(
                            java.util.UUID.randomUUID().toString().replace("-", ""),
                            kind,
                            objectRef,
                            PayloadDigest.sha256(kind, payload == null ? "" : payload),
                            "v1",
                            runId,
                            ArtifactClassification.INTERNAL));
        } catch (RuntimeException observationFailure) {
            log.warn("analysis artifact observe failed: {}", observationFailure.getMessage());
        }
    }
}
