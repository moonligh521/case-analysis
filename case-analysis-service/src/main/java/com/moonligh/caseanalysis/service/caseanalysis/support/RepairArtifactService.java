package com.moonligh.caseanalysis.service.caseanalysis.support;

import com.moonligh.consult.framework.runtime.execution.PayloadDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** 修复工件。Patch 不能改原件。 */
@Component
public class RepairArtifactService {

    public static final String SOURCE = "SOURCE";
    public static final String PATCH = "PATCH";
    public static final String CANDIDATE = "CANDIDATE";
    public static final String POST_VALIDATION = "POST_VALIDATION";

    public record Artifact(String artifactId, String jobId, String kind, String contentHash, String objectRef) {}

    private final Map<String, Artifact> byHash = new ConcurrentHashMap<>();
    private final Map<String, Artifact> latestByJobKind = new ConcurrentHashMap<>();

    public Artifact save(String jobId, String kind, String payload) {
        if (jobId == null || jobId.isBlank()) {
            throw new IllegalArgumentException("jobId 不能为空");
        }
        Artifact source = latestByJobKind.get(jobId + ":" + SOURCE);
        if (PATCH.equals(kind) && source != null) {
            String sourcePayloadHash = PayloadDigest.sha256(SOURCE, payload == null ? "" : payload);
            if (source.contentHash().equals(sourcePayloadHash)) {
                throw new IllegalArgumentException("Patch 不能改原件");
            }
        }
        String hash = PayloadDigest.sha256(kind, payload == null ? "" : payload);
        String key = jobId + ":" + kind + ":" + hash;
        Artifact artifact = byHash.computeIfAbsent(
                key, ignored -> new Artifact("ra-" + hash.substring(0, 12), jobId, kind, hash, payload));
        latestByJobKind.put(jobId + ":" + kind, artifact);
        return artifact;
    }

    public Artifact requireSource(String jobId) {
        Artifact source = latestByJobKind.get(jobId + ":" + SOURCE);
        if (source == null) {
            throw new IllegalArgumentException("缺少原工件");
        }
        return source;
    }
}
