package com.moonligh.caseanalysis.service.caseanalysis;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
public final class InMemoryCaseAnalysisWriteActionStore implements CaseAnalysisWriteActionStore {
    private final ConcurrentHashMap<String, CaseAnalysisWriteActionRecord> rows = new ConcurrentHashMap<>();

    @Override
    public Optional<CaseAnalysisWriteActionRecord> find(String sessionId, String actionId) {
        return Optional.ofNullable(rows.get(key(sessionId, actionId)));
    }

    @Override
    public boolean claim(CaseAnalysisWriteActionRecord record) {
        return rows.putIfAbsent(key(record.sessionId(), record.actionId()), record) == null;
    }

    @Override
    public boolean transition(
            String sessionId, String actionId, String expectedStatus, String nextStatus,
            String responseJson, String errorCode, String errorMessage, Instant updatedAt) {
        String key = key(sessionId, actionId);
        boolean[] changed = {false};
        rows.computeIfPresent(key, (ignored, current) -> {
            if (!expectedStatus.equals(current.status())) {
                return current;
            }
            changed[0] = true;
            return current.withStatus(nextStatus, responseJson, errorCode, errorMessage, updatedAt);
        });
        return changed[0];
    }

    private static String key(String sessionId, String actionId) {
        return sessionId + '\u0000' + actionId;
    }
}
