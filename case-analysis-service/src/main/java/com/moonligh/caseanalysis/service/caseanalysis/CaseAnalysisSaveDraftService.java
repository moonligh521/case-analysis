package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SaveDraftReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Atomic, non-running persistence boundary for the four-step workbench drafts. */
@Service
@RequiredArgsConstructor
public class CaseAnalysisSaveDraftService {

    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisSessionRevisionService revisionService;
    private final ObjectMapper objectMapper;
    private final CaseAnalysisSupport support;
    private final CaseCauseGate caseCauseGate;
    private final CaseKnowledgeProjector knowledgeProjector;
    private final ScenarioCapabilityRegistry scenarioCapabilityRegistry;
    private final CanonicalIssueAnalysisService canonicalIssueAnalysisService;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;

    public boolean save(SaveDraftReq req) {
        validate(req);
        CaseAnalysisRevisionLayer layer = switch (req.getStep()) {
            case 1 -> CaseAnalysisRevisionLayer.INPUT;
            case 2 -> CaseAnalysisRevisionLayer.FACT;
            case 3 -> CaseAnalysisRevisionLayer.ISSUE;
            default -> throw error("STEP_NOT_ALLOWED", "draft step 仅支持 1-3");
        };
        java.util.Optional<Boolean> replay = writeCoordinator.replaySucceeded(
                req, layer, "DRAFT_SAVE_" + req.getStep(), req, Boolean.class);
        if (replay.isPresent()) return replay.get();
        CaseAnalysisSessionDocument current = repository.findById(req.getSessionId())
                .orElseThrow(() -> new IllegalArgumentException("会话不存在：sessionId=" + req.getSessionId()));
        rejectRunning(current);
        long currentRevision = layer.current(current);
        if (currentRevision != req.getExpectedRevision()) {
            throw error("REVISION_CONFLICT",
                    "expectedRevision=" + req.getExpectedRevision() + ", currentRevision=" + currentRevision);
        }
        if (isCanonicalNoOp(current, req.getStep(), req.getPayload())) {
            return false;
        }
        return writeCoordinator.executePure(
                req, layer, "DRAFT_SAVE_" + req.getStep(), req,
                true, Boolean.class, doc -> {
            switch (req.getStep()) {
                case 1 -> saveStep1(doc, req.getPayload());
                case 2 -> saveStep2(doc, req.getPayload());
                case 3 -> saveStep3(doc, req.getPayload());
                default -> throw error("STEP_NOT_ALLOWED", "draft step 仅支持 1-3");
            }
        doc.setLastDraftActionId(req.getActionId());
        doc.setLastDraftStep(req.getStep());
        doc.setLastDraftExpectedRevision(req.getExpectedRevision());
        return false;
                });
    }

    private boolean isCanonicalNoOp(
            CaseAnalysisSessionDocument doc, int step, Map<String, Object> payload) {
        Object incoming;
        Object current;
        switch (step) {
            case 1 -> {
                incoming = objectMapper.convertValue(payload, CaseSyncSnapshot.class);
                current = doc.getSync();
            }
            case 2 -> {
                CaseOrganizeSnapshot converted =
                        objectMapper.convertValue(payload, CaseOrganizeSnapshot.class);
                incoming = caseCauseGate.normalize(converted, true, null, false);
                current = doc.getOrganize();
            }
            case 3 -> {
                Object rows = payload.getOrDefault("disputes", payload.get("items"));
                JavaType type =
                        objectMapper.getTypeFactory().constructCollectionType(List.class, CaseDisputeItem.class);
                incoming = rows == null ? List.of() : objectMapper.convertValue(rows, type);
                current = doc.getDisputes();
            }
            default -> throw error("STEP_NOT_ALLOWED", "draft step 仅支持 1-3");
        }
        if (current == null) {
            return false;
        }
        try {
            ObjectMapper canonical = objectMapper.copy()
                    .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
                    .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
            return canonical.writeValueAsString(incoming)
                    .equals(canonical.writeValueAsString(current));
        } catch (Exception e) {
            throw new IllegalStateException("draft canonical payload 比较失败", e);
        }
    }

    private void saveStep1(CaseAnalysisSessionDocument doc, Map<String, Object> payload) {
        CaseSyncSnapshot snapshot = objectMapper.convertValue(payload, CaseSyncSnapshot.class);
        support.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
        doc.setSync(snapshot);
        doc.setStep(CaseAnalysisStepEnum.SYNC.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        List<String> attachmentIds = new ArrayList<>();
        for (Map<String, Object> item : snapshot.getSelectedAttachments()) {
            Object id = item == null ? null : item.get("attachmentId");
            if (id != null && StringUtils.hasText(String.valueOf(id))) {
                attachmentIds.add(String.valueOf(id));
            }
        }
        doc.setAttachmentIds(attachmentIds);
        if (StringUtils.hasText(snapshot.getSummary())) {
            doc.setTitle(snapshot.getSummary().trim().substring(0, Math.min(40, snapshot.getSummary().trim().length())));
        }
    }

    private void saveStep2(CaseAnalysisSessionDocument doc, Map<String, Object> payload) {
        CaseOrganizeSnapshot incoming = objectMapper.convertValue(payload, CaseOrganizeSnapshot.class);
        CaseOrganizeSnapshot normalized = caseCauseGate.normalize(incoming, true, null, false);
        OrganizeFactSeedGuard.apply(normalized);
        support.clearDownstream(doc, CaseAnalysisStepEnum.ORGANIZE);
        doc.setOrganize(normalized);
        var graph = knowledgeProjector.project(doc.getSessionId(), doc.getSync(), normalized);
        scenarioCapabilityRegistry.enrich(graph);
        doc.setKnowledgeGraph(graph);
        doc.setStep(CaseAnalysisStepEnum.ORGANIZE.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
    }

    private void saveStep3(CaseAnalysisSessionDocument doc, Map<String, Object> payload) {
        Object rows = payload.getOrDefault("disputes", payload.get("items"));
        JavaType type = objectMapper.getTypeFactory().constructCollectionType(List.class, CaseDisputeItem.class);
        List<CaseDisputeItem> disputes = rows == null ? List.of() : objectMapper.convertValue(rows, type);
        boolean canonical = canonicalIssueAnalysisService != null
                && doc.getAnalysisIssues() != null
                && !doc.getAnalysisIssues().isEmpty();
        if (canonical) {
            String target = doc.getAnalysisIssues().get(0).getIssueId();
            support.invalidateAfterDisputeRegen(doc);
            canonicalIssueAnalysisService.rebindAfterRevisionAdvance(doc, target);
            canonicalIssueAnalysisService.applySavedDisputes(doc, disputes);
        } else {
            if (disputes.isEmpty()) {
                throw new IllegalArgumentException("争议焦点不能为空");
            }
            support.clearDownstream(doc, CaseAnalysisStepEnum.DISPUTE);
            doc.setDisputes(new ArrayList<>(disputes));
        }
        doc.setStep(CaseAnalysisStepEnum.DISPUTE.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
    }

    private static void validate(SaveDraftReq req) {
        if (req == null || !StringUtils.hasText(req.getSessionId())
                || req.getStep() == null || req.getExpectedRevision() == null
                || !StringUtils.hasText(req.getActionId()) || req.getPayload() == null) {
            throw new IllegalArgumentException("draft save 参数不完整");
        }
    }

    private static void rejectRunning(CaseAnalysisSessionDocument doc) {
        if (CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())
                || "RUNNING".equals(doc.getExecutionStatus())
                || "REPAIRING".equals(doc.getExecutionStatus())) {
            throw error("RUNNING", "当前会话正在分析中");
        }
    }

    private static boolean isReplay(CaseAnalysisSessionDocument doc, SaveDraftReq req) {
        return req.getActionId().equals(doc.getLastDraftActionId())
                && req.getStep().equals(doc.getLastDraftStep())
                && req.getExpectedRevision().equals(doc.getLastDraftExpectedRevision());
    }

    private static CaseAnalysisNextStepAction actionFor(int step) {
        return switch (step) {
            case 1 -> CaseAnalysisNextStepAction.STEP1_NEXT;
            case 2 -> CaseAnalysisNextStepAction.STEP2_NEXT;
            case 3 -> CaseAnalysisNextStepAction.STEP3_NEXT;
            default -> throw error("STEP_NOT_ALLOWED", "draft step 仅支持 1-3");
        };
    }

    private static LegalAiException error(String code, String message) {
        return new LegalAiException(code, message);
    }
}
