package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.req.RevisionedActionReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class CaseAnalysisWriteActionCoordinator {
    private static final Duration TTL = Duration.ofHours(24);
    private static final Duration RUNNING_LEASE = Duration.ofSeconds(30);

    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisWriteActionStore store;
    private final ObjectMapper objectMapper;
    private final ObjectMapper canonicalMapper;

    public CaseAnalysisWriteActionCoordinator(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisWriteActionStore store,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.store = store;
        this.objectMapper = objectMapper;
        this.canonicalMapper = objectMapper.copy()
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public <T> T executePure(
            RevisionedActionReq request,
            CaseAnalysisRevisionLayer layer,
            String actionType,
            Object fingerprintPayload,
            boolean advanceRevision,
            Class<T> responseType,
            PureSessionMutation<T> mutation) {
        validate(request, layer, actionType);
        String fingerprint = fingerprint(actionType, layer, request, fingerprintPayload);
        CaseAnalysisWriteActionRecord record = store.find(request.getSessionId(), request.getActionId())
                .orElse(null);
        if (record != null) {
            verifyIdentity(record, request, layer, actionType, fingerprint);
            if ("SUCCEEDED".equals(record.status())) return readResponse(record.responseJson(), responseType);
            if ("FAILED".equals(record.status()) || "CONFLICT".equals(record.status())) {
                throw error(record.errorCode() == null ? record.status() : record.errorCode(),
                        record.errorMessage() == null ? "动作已终止" : record.errorMessage());
            }
            if (isLeasedExecution(record.status())
                    && record.updatedAt().plus(RUNNING_LEASE).isAfter(Instant.now())) {
                throw error("ACTION_RUNNING", "相同 actionId 正在执行");
            }
            if (isLeasedExecution(record.status())) {
                String nextLease = nextRecoveryStatus(record.status());
                if (!store.transition(record.sessionId(), record.actionId(), record.status(),
                        nextLease, record.responseJson(), null, null, Instant.now())) {
                    return executePure(request, layer, actionType, fingerprintPayload,
                            advanceRevision, responseType, mutation);
                }
                record = store.find(record.sessionId(), record.actionId()).orElseThrow();
            }
        } else {
            CaseAnalysisSessionDocument current = load(request.getSessionId());
            rejectOccupiedOrRunning(current);
            verifyRevision(current, layer, request.getExpectedRevision());
            record = newRecord(request, layer, actionType, fingerprint);
            if (!store.claim(record)) {
                return executePure(request, layer, actionType, fingerprintPayload,
                        advanceRevision, responseType, mutation);
            }
        }
        CaseAnalysisSessionDocument fresh = load(request.getSessionId());
        if ("PREPARED".equals(record.status())
                && request.getActionId().equals(fresh.getWriteActionId())
                && "SUCCEEDED".equals(fresh.getWriteActionStatus())
                && (!advanceRevision || layer.current(fresh) == request.getExpectedRevision() + 1)) {
            store.transition(record.sessionId(), record.actionId(), "PREPARED", "SUCCEEDED",
                    record.responseJson(), null, null, Instant.now());
            return readResponse(record.responseJson(), responseType);
        }
        rejectOccupiedOrRunningExcept(fresh, request.getActionId());
        verifyRevision(fresh, layer, request.getExpectedRevision());
        T response;
        try {
            response = mutation.apply(fresh);
        } catch (RuntimeException failure) {
            store.transition(record.sessionId(), record.actionId(), record.status(), "FAILED",
                    record.responseJson(), "WRITE_FAILED", failure.getMessage(), Instant.now());
            throw failure;
        }
        if (advanceRevision) layer.set(fresh, request.getExpectedRevision() + 1);
        markSessionAction(fresh, record, "SUCCEEDED", null);
        String responseJson = writeResponse(response);
        String currentStatus = "PREPARED".equals(record.status()) ? "PREPARED" : record.status();
        if (!"PREPARED".equals(currentStatus)
                && !store.transition(record.sessionId(), record.actionId(), currentStatus,
                        "PREPARED", responseJson, null, null, Instant.now())) {
            throw error("ACTION_STATE_CONFLICT", "无法持久化纯写 prepared response");
        }
        if (!repository.updateIfVersion(fresh, version(fresh))) {
            store.transition(record.sessionId(), record.actionId(), "PREPARED", "CONFLICT",
                    responseJson, "REVISION_CONFLICT", "session CAS 失败", Instant.now());
            throw error("REVISION_CONFLICT", "session CAS 失败");
        }
        if (!store.transition(record.sessionId(), record.actionId(), "PREPARED", "SUCCEEDED",
                responseJson, null, null, Instant.now())) {
            throw error("ACTION_STATE_CONFLICT", "session 已提交但 action 未完成");
        }
        return response;
    }

    public <T> Optional<T> replaySucceeded(
            RevisionedActionReq request,
            CaseAnalysisRevisionLayer layer,
            String actionType,
            Object fingerprintPayload,
            Class<T> responseType) {
        validate(request, layer, actionType);
        Optional<CaseAnalysisWriteActionRecord> existing =
                store.find(request.getSessionId(), request.getActionId());
        if (existing.isEmpty()) return Optional.empty();
        CaseAnalysisWriteActionRecord record = existing.get();
        verifyIdentity(record, request, layer, actionType,
                fingerprint(actionType, layer, request, fingerprintPayload));
        if ("SUCCEEDED".equals(record.status())) {
            return Optional.of(readResponse(record.responseJson(), responseType));
        }
        if ("FAILED".equals(record.status()) || "CONFLICT".equals(record.status())) {
            throw error(record.errorCode() == null ? record.status() : record.errorCode(),
                    record.errorMessage() == null ? "动作已终止" : record.errorMessage());
        }
        return Optional.empty();
    }

    public <E, T> T executeExternal(
            RevisionedActionReq request,
            CaseAnalysisRevisionLayer layer,
            String actionType,
            Object fingerprintPayload,
            boolean advanceRevision,
            Class<E> externalResultType,
            Class<T> responseType,
            ExternalAction<E> externalAction,
            ExternalFinalizer<E, T> finalizer) {
        validate(request, layer, actionType);
        String fingerprint = fingerprint(actionType, layer, request, fingerprintPayload);
        CaseAnalysisWriteActionRecord record = store.find(request.getSessionId(), request.getActionId())
                .orElse(null);
        if (record != null) {
            verifyIdentity(record, request, layer, actionType, fingerprint);
            if ("SUCCEEDED".equals(record.status())) return readResponse(record.responseJson(), responseType);
            if ("FAILED".equals(record.status()) || "CONFLICT".equals(record.status())) {
                throw error(record.errorCode() == null ? record.status() : record.errorCode(),
                        record.errorMessage() == null ? "动作已终止" : record.errorMessage());
            }
            if (isLeasedExecution(record.status())
                    && record.updatedAt().plus(RUNNING_LEASE).isAfter(Instant.now())) {
                throw error("ACTION_RUNNING", "相同 actionId 正在执行");
            }
            if (isLeasedExecution(record.status())) {
                String nextLease = nextRecoveryStatus(record.status());
                if (!store.transition(record.sessionId(), record.actionId(), record.status(),
                        nextLease, record.responseJson(), null, null, Instant.now())) {
                    return executeExternal(request, layer, actionType, fingerprintPayload,
                            advanceRevision, externalResultType, responseType, externalAction, finalizer);
                }
                record = store.find(record.sessionId(), record.actionId()).orElseThrow();
            }
        } else {
            CaseAnalysisSessionDocument current = load(request.getSessionId());
            rejectOccupiedOrRunning(current);
            verifyRevision(current, layer, request.getExpectedRevision());
            record = newRecord(request, layer, actionType, fingerprint);
            if (!store.claim(record)) {
                return executeExternal(request, layer, actionType, fingerprintPayload,
                        advanceRevision, externalResultType, responseType, externalAction, finalizer);
            }
            claimSession(current, record);
        }
        E externalResult;
        String preparedResponseJson = null;
        if ("EXTERNAL_PREPARED".equals(record.status())) {
            ExternalCheckpoint checkpoint = readResponse(record.responseJson(), ExternalCheckpoint.class);
            externalResult = readResponse(checkpoint.externalJson(), externalResultType);
            preparedResponseJson = checkpoint.finalJson();
        } else if ("EXTERNAL_APPLIED".equals(record.status())) {
            externalResult = readResponse(record.responseJson(), externalResultType);
        } else {
            try {
                externalResult = externalAction.apply(request.getActionId());
            } catch (RuntimeException failure) {
                store.transition(record.sessionId(), record.actionId(), record.status(), "FAILED",
                        record.responseJson(), "EXTERNAL_FAILED", failure.getMessage(), Instant.now());
                markClaimFailure(record, failure.getMessage());
                throw failure;
            }
            String externalJson = writeResponse(externalResult);
            if (!store.transition(record.sessionId(), record.actionId(), record.status(),
                    "EXTERNAL_APPLIED", externalJson, null, null, Instant.now())) {
                throw error("ACTION_STATE_CONFLICT", "无法持久化 external checkpoint");
            }
            record = store.find(record.sessionId(), record.actionId()).orElseThrow();
        }
        CaseAnalysisSessionDocument fresh = load(request.getSessionId());
        verifySessionClaim(fresh, record);
        if ("EXTERNAL_PREPARED".equals(record.status())
                && "SUCCEEDED".equals(fresh.getWriteActionStatus())
                && (!advanceRevision || layer.current(fresh) == request.getExpectedRevision() + 1)) {
            if (!store.transition(record.sessionId(), record.actionId(), "EXTERNAL_PREPARED", "SUCCEEDED",
                    preparedResponseJson, null, null, Instant.now())) {
                throw error("ACTION_STATE_CONFLICT", "session 已提交但 action 未完成");
            }
            return readResponse(preparedResponseJson, responseType);
        }
        verifyRevision(fresh, layer, request.getExpectedRevision());
        T response;
        try {
            response = finalizer.apply(fresh, externalResult);
        } catch (RuntimeException failure) {
            store.transition(record.sessionId(), record.actionId(), record.status(), "FAILED",
                    record.responseJson(), "FINALIZER_FAILED", failure.getMessage(), Instant.now());
            markClaimFailure(record, failure.getMessage());
            throw failure;
        }
        String responseJson = writeResponse(response);
        if (!"EXTERNAL_PREPARED".equals(record.status())) {
            ExternalCheckpoint checkpoint =
                    new ExternalCheckpoint(writeResponse(externalResult), responseJson);
            if (!store.transition(record.sessionId(), record.actionId(), "EXTERNAL_APPLIED",
                    "EXTERNAL_PREPARED", writeResponse(checkpoint), null, null, Instant.now())) {
                throw error("ACTION_STATE_CONFLICT", "无法持久化 session finalizer checkpoint");
            }
            record = store.find(record.sessionId(), record.actionId()).orElseThrow();
        }
        if (advanceRevision) layer.set(fresh, request.getExpectedRevision() + 1);
        markSessionAction(fresh, record, "SUCCEEDED", null);
        if (!repository.updateIfVersion(fresh, version(fresh))) {
            store.transition(record.sessionId(), record.actionId(), "EXTERNAL_PREPARED", "CONFLICT",
                    record.responseJson(), "REVISION_CONFLICT", "external 已 checkpoint，session CAS 失败",
                    Instant.now());
            throw error("REVISION_CONFLICT", "external 已 checkpoint，session CAS 失败");
        }
        if (!store.transition(record.sessionId(), record.actionId(), "EXTERNAL_PREPARED", "SUCCEEDED",
                responseJson, null, null, Instant.now())) {
            throw error("ACTION_STATE_CONFLICT", "session 已提交但 action 未完成");
        }
        return response;
    }

    private CaseAnalysisWriteActionRecord newRecord(
            RevisionedActionReq request, CaseAnalysisRevisionLayer layer,
            String actionType, String fingerprint) {
        Instant now = Instant.now();
        return new CaseAnalysisWriteActionRecord(
                request.getSessionId(), request.getActionId(), actionType, layer,
                request.getExpectedRevision(), fingerprint, "RUNNING", null, null, null,
                now, now, now.plus(TTL));
    }

    private record ExternalCheckpoint(String externalJson, String finalJson) {}

    private void markClaimFailure(CaseAnalysisWriteActionRecord record, String message) {
        CaseAnalysisSessionDocument current = load(record.sessionId());
        if (!record.actionId().equals(current.getWriteActionId())) return;
        int rowVersion = version(current);
        current.setWriteActionStatus("FAILED");
        current.setWriteActionError(message);
        repository.updateIfVersion(current, rowVersion);
    }

    private static void markSessionAction(
            CaseAnalysisSessionDocument doc, CaseAnalysisWriteActionRecord record,
            String status, String errorMessage) {
        doc.setWriteActionId(record.actionId());
        doc.setWriteActionType(record.actionType());
        doc.setWriteActionRevisionLayer(record.revisionLayer().name());
        doc.setWriteActionExpectedRevision(record.expectedRevision());
        doc.setWriteActionStatus(status);
        doc.setWriteActionError(errorMessage);
    }

    private static void rejectOccupiedOrRunningExcept(
            CaseAnalysisSessionDocument doc, String ownActionId) {
        if (StringUtils.hasText(doc.getWriteActionId())
                && !ownActionId.equals(doc.getWriteActionId())
                && ("RUNNING".equals(doc.getWriteActionStatus())
                    || "EXTERNAL_APPLIED".equals(doc.getWriteActionStatus()))) {
            throw error("ACTION_RUNNING", "另一个写动作正在执行");
        }
        if (CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())
                || "RUNNING".equals(doc.getExecutionStatus())
                || "REPAIRING".equals(doc.getExecutionStatus())) {
            throw error("RUNNING", "当前会话正在分析中");
        }
    }

    public boolean executeDelete(RevisionedActionReq request) {
        validate(request, CaseAnalysisRevisionLayer.INPUT, "CASE_DELETE");
        String fingerprint = fingerprint(
                "CASE_DELETE", CaseAnalysisRevisionLayer.INPUT, request, request);
        Optional<CaseAnalysisWriteActionRecord> existing =
                store.find(request.getSessionId(), request.getActionId());
        if (existing.isPresent()) {
            CaseAnalysisWriteActionRecord row = existing.get();
            verifyIdentity(row, request, CaseAnalysisRevisionLayer.INPUT, "CASE_DELETE", fingerprint);
            if ("SUCCEEDED".equals(row.status())) return true;
            if ("RUNNING".equals(row.status()) && repository.findById(request.getSessionId()).isEmpty()) {
                if (!store.transition(row.sessionId(), row.actionId(), "RUNNING", "SUCCEEDED",
                        "true", null, null, Instant.now())) {
                    throw error("ACTION_STATE_CONFLICT", "删除已生效但无法完成 action 状态");
                }
                return true;
            }
            throw error("ACTION_RUNNING", "删除动作正在执行");
        }
        CaseAnalysisSessionDocument doc = load(request.getSessionId());
        rejectOccupiedOrRunning(doc);
        verifyRevision(doc, CaseAnalysisRevisionLayer.INPUT, request.getExpectedRevision());
        Instant now = Instant.now();
        CaseAnalysisWriteActionRecord claim = new CaseAnalysisWriteActionRecord(
                request.getSessionId(), request.getActionId(), "CASE_DELETE",
                CaseAnalysisRevisionLayer.INPUT, request.getExpectedRevision(), fingerprint,
                "RUNNING", null, null, null, now, now, now.plus(TTL));
        if (!store.claim(claim)) {
            return executeDelete(request);
        }
        if (!repository.deleteIfVersion(request.getSessionId(), version(doc))) {
            store.transition(claim.sessionId(), claim.actionId(), "RUNNING", "CONFLICT",
                    null, "REVISION_CONFLICT", "delete CAS 失败", Instant.now());
            throw error("REVISION_CONFLICT", "delete CAS 失败");
        }
        if (!store.transition(claim.sessionId(), claim.actionId(), "RUNNING", "SUCCEEDED",
                "true", null, null, Instant.now())) {
            throw error("ACTION_STATE_CONFLICT", "删除成功但 action 状态未完成");
        }
        return true;
    }

    private void claimSession(
            CaseAnalysisSessionDocument doc, CaseAnalysisWriteActionRecord claim) {
        int rowVersion = version(doc);
        doc.setWriteActionId(claim.actionId());
        doc.setWriteActionType(claim.actionType());
        doc.setWriteActionRevisionLayer(claim.revisionLayer().name());
        doc.setWriteActionExpectedRevision(claim.expectedRevision());
        doc.setWriteActionStatus("RUNNING");
        doc.setWriteActionError(null);
        if (!repository.updateIfVersion(doc, rowVersion)) {
            store.transition(claim.sessionId(), claim.actionId(), "RUNNING", "CONFLICT",
                    null, "REVISION_CONFLICT", "session claim CAS 失败", Instant.now());
            throw error("REVISION_CONFLICT", "session claim CAS 失败");
        }
    }

    private static void verifySessionClaim(
            CaseAnalysisSessionDocument doc, CaseAnalysisWriteActionRecord record) {
        if (!record.actionId().equals(doc.getWriteActionId())
                || !record.actionType().equals(doc.getWriteActionType())
                || !record.revisionLayer().name().equals(doc.getWriteActionRevisionLayer())
                || doc.getWriteActionExpectedRevision() == null
                || doc.getWriteActionExpectedRevision() != record.expectedRevision()) {
            throw error("ACTION_RECONCILIATION_CONFLICT", "session claim 与持久 action 不匹配");
        }
    }

    private static void verifyIdentity(
            CaseAnalysisWriteActionRecord record,
            RevisionedActionReq request,
            CaseAnalysisRevisionLayer layer,
            String actionType,
            String fingerprint) {
        if (!java.util.Objects.equals(record.requestFingerprint(), fingerprint)
                || !java.util.Objects.equals(record.actionType(), actionType)
                || record.revisionLayer() != layer
                || record.expectedRevision() != request.getExpectedRevision()) {
            throw error("IDEMPOTENCY_CONFLICT",
                    "同一 sessionId/actionId 的 action、revision layer 或 payload 不一致");
        }
    }

    private static void verifyRevision(
            CaseAnalysisSessionDocument doc, CaseAnalysisRevisionLayer layer, long expected) {
        long current = layer.current(doc);
        if (current != expected) {
            throw error("REVISION_CONFLICT",
                    "expectedRevision=" + expected + ", currentRevision=" + current
                            + ", revisionLayer=" + layer);
        }
    }

    private static void rejectOccupiedOrRunning(CaseAnalysisSessionDocument doc) {
        if (StringUtils.hasText(doc.getWriteActionId())
                && ("RUNNING".equals(doc.getWriteActionStatus())
                    || "BUSINESS_APPLIED".equals(doc.getWriteActionStatus())
                    || "EXTERNAL_APPLIED".equals(doc.getWriteActionStatus())
                    || "EXTERNAL_PREPARED".equals(doc.getWriteActionStatus())
                    || "PENDING_RECONCILIATION".equals(doc.getWriteActionStatus()))) {
            throw error("ACTION_RUNNING", "另一个写动作正在执行或等待 reconciliation");
        }
        if (CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())
                || "RUNNING".equals(doc.getExecutionStatus())
                || "REPAIRING".equals(doc.getExecutionStatus())) {
            throw error("RUNNING", "当前会话正在分析中");
        }
    }

    private CaseAnalysisSessionDocument load(String sessionId) {
        return repository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在：sessionId=" + sessionId));
    }

    private String fingerprint(
            String actionType, CaseAnalysisRevisionLayer layer,
            RevisionedActionReq request, Object payload) {
        try {
            String canonical = actionType + '\n' + layer.name() + '\n'
                    + request.getSessionId() + '\n' + request.getExpectedRevision() + '\n'
                    + canonicalMapper.writeValueAsString(payload);
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalArgumentException("无法规范化 action payload", e);
        }
    }

    private String writeResponse(Object response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (Exception e) {
            throw new IllegalStateException("无法持久化 action response", e);
        }
    }

    private <T> T readResponse(String json, Class<T> responseType) {
        try {
            return objectMapper.readValue(json, responseType);
        } catch (Exception e) {
            throw new IllegalStateException("无法恢复 action response", e);
        }
    }

    private static int version(CaseAnalysisSessionDocument doc) {
        return doc.getRowVersion() == null ? 0 : doc.getRowVersion();
    }

    private static boolean isLeasedExecution(String status) {
        return "RUNNING".equals(status) || (status != null && status.startsWith("RECOVERING_"));
    }

    private static String nextRecoveryStatus(String status) {
        return "RECOVERING_A".equals(status) ? "RECOVERING_B" : "RECOVERING_A";
    }

    private static void validate(
            RevisionedActionReq request, CaseAnalysisRevisionLayer layer, String actionType) {
        if (request == null || !StringUtils.hasText(request.getSessionId())
                || request.getExpectedRevision() == null
                || !StringUtils.hasText(request.getActionId())
                || layer == null || !StringUtils.hasText(actionType)) {
            throw new IllegalArgumentException(
                    "write action 必须包含 sessionId/expectedRevision/actionId/revisionLayer/actionType");
        }
    }

    private static LegalAiException error(String code, String message) {
        return new LegalAiException(code, message);
    }

    @FunctionalInterface
    public interface PureSessionMutation<T> {
        T apply(CaseAnalysisSessionDocument fresh);
    }

    @FunctionalInterface
    public interface ExternalAction<E> {
        E apply(String actionId);
    }

    @FunctionalInterface
    public interface ExternalFinalizer<E, T> {
        T apply(CaseAnalysisSessionDocument fresh, E externalResult);
    }
}
