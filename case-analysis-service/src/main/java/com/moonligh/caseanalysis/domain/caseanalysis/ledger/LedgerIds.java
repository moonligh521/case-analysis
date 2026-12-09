package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class LedgerIds {
    private LedgerIds() {}

    static String proposition(String sessionId, String revision, String factId) {
        return "AP-" + uuid(sessionId + "|" + revision + "|P|" + factId);
    }

    static String element(String sessionId, String revision, String packCode, String elementCode) {
        return "AE-" + uuid(sessionId + "|" + revision + "|E|" + packCode + "|" + elementCode);
    }

    private static UUID uuid(String seed) {
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }
}
