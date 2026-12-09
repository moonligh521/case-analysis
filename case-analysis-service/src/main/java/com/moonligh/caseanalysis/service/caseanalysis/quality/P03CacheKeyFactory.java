package com.moonligh.caseanalysis.service.caseanalysis.quality;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class P03CacheKeyFactory {

    private static final String SCHEMA_VERSION = "p03-narrative-v2|PENDING_CHECK_SCHEMA_VERSION=v2";

    public String create(
            P03NarrativePayload payload,
            P03EvidenceLedger ledger,
            String promptVersion,
            String modelId) {
        String normalized = normalizeUserInput(payload) + "|"
                + ledger.evidenceHash() + "|"
                + (promptVersion == null ? "" : promptVersion) + "|"
                + (modelId == null ? "" : modelId) + "|"
                + SCHEMA_VERSION;
        return P03EvidenceLedgerCompiler.sha256(normalized);
    }

    private static String normalizeUserInput(P03NarrativePayload payload) {
        if (payload == null || !StringUtils.hasText(payload.inputHash())) {
            return "";
        }
        return payload.inputHash();
    }

    public String schemaVersion() {
        return SCHEMA_VERSION;
    }
}
