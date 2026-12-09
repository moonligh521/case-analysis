package com.moonligh.caseanalysis.controller.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemStatusReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionRejectReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SaveDraftReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SessionIdReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemRegenRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionRunsListRes;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSaveDraftService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRuntimeVersion;
import com.moonligh.caseanalysis.service.caseanalysis.specialresearch.SpecialResearchService;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 案情分析会话唯一入口（sessionId ≡ caseId），委托 {@link CaseAnalysisOrchestrator}。
 */
@RestController
@RequestMapping("/legal-ai/cases")
@RequiredArgsConstructor
public class CaseAnalysisCasesController {

    private final CaseAnalysisOrchestrator orchestrator;
    private final SpecialResearchService specialResearchService;
    private final CaseAnalysisRuntimeVersion runtimeVersion;
    private final CaseAnalysisSaveDraftService saveDraftService;

    @PostMapping({"", "/create"})
    public Map<String, Object> create(@RequestBody(required = false) Map<String, String> body) {
        String sessionId = orchestrator.createSession();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sessionId);
        out.put("caseId", sessionId);
        out.put("runtimeVersion", runtimeVersion.snapshot());
        return out;
    }

    @GetMapping("/runtime-version")
    public Map<String, Object> runtimeVersion() {
        return runtimeVersion.snapshot();
    }

    @PostMapping("/runtime-version")
    public Map<String, Object> runtimeVersionPost() {
        return runtimeVersion.snapshot();
    }

    @PostMapping("/list")
    public SessionListRes list(@RequestBody(required = false) Map<String, Object> body) {
        int limit = 50;
        if (body != null && body.get("limit") instanceof Number n) {
            limit = n.intValue();
        }
        return orchestrator.list(limit);
    }

    @PostMapping("/detail")
    public SessionDetailRes detail(@Valid @RequestBody SessionIdReq req) {
        return orchestrator.detail(req.getSessionId());
    }

    @PostMapping("/next-step")
    public NextStepRes nextStep(@Valid @RequestBody NextStepReq req) {
        return orchestrator.nextStep(req);
    }

    @PostMapping("/next-step/status")
    public NextStepStatusRes nextStepStatus(@Valid @RequestBody SessionIdReq req) {
        return orchestrator.nextStepStatus(req.getSessionId());
    }

    @PostMapping("/draft/save")
    public SessionDetailRes saveDraft(@Valid @RequestBody SaveDraftReq req) {
        boolean replay = saveDraftService.save(req);
        SessionDetailRes detail = orchestrator.detail(req.getSessionId());
        detail.setDraftIdempotentReplay(replay);
        return detail;
    }

    @PostMapping("/runs/list")
    public SessionRunsListRes runsList(@Valid @RequestBody SessionIdReq req) {
        return orchestrator.listRuns(req.getSessionId());
    }

    @PostMapping("/delete")
    public Map<String, Boolean> delete(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.CaseDeleteReq req) {
        orchestrator.delete(req);
        return Map.of("ok", true);
    }

    @PostMapping("/attachments/remove")
    public SessionDetailRes removeAttachment(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.AttachmentRemoveReq req) {
        return orchestrator.removeAttachment(req);
    }

    @PostMapping("/disputes/item/regen")
    public DisputeItemRegenRes disputeItemRegen(@Valid @RequestBody DisputeItemRegenReq req) {
        return orchestrator.regenDisputeItem(req);
    }

    @PostMapping("/disputes/item/status")
    public DisputeItemStatusRes disputeItemStatus(@Valid @RequestBody DisputeItemStatusReq req) {
        return orchestrator.disputeItemStatus(req);
    }

    /** 补充专项法源研究：异步任务，不自动改写当前展示结论。 */
    @PostMapping("/special-research/start")
    public Map<String, Object> specialResearchStart(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.SpecialResearchStartReq req) {
        return specialResearchService.start(req);
    }

    @PostMapping("/special-research/status")
    public Map<String, Object> specialResearchStatus(@Valid @RequestBody SessionIdReq req) {
        return specialResearchService.status(req.getSessionId());
    }

    @PostMapping("/results/regen")
    public SessionDetailRes resultsRegen(@Valid @RequestBody ResultsRegenReq req) {
        return orchestrator.startRegenTab(req);
    }

    @PostMapping("/results/re-audit")
    public SessionDetailRes resultsReAudit(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsReAuditReq req) {
        return orchestrator.reAuditResults(req);
    }

    @PostMapping("/export")
    public DocxExportResult export(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsExportReq req) {
        return orchestrator.exportResults(req);
    }

    @PostMapping("/export/status")
    public com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord exportStatus(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.ExportStatusReq req) {
        return orchestrator.exportStatus(req);
    }

    @PostMapping("/party-resolution/confirm")
    public SessionDetailRes confirmPartyResolution(@Valid @RequestBody PartyResolutionConfirmReq req) {
        return orchestrator.confirmPartyResolution(req);
    }

    @PostMapping("/party-resolution/reject")
    public SessionDetailRes rejectPartyResolution(@Valid @RequestBody PartyResolutionRejectReq req) {
        return orchestrator.rejectPartyResolution(req);
    }

    @PostMapping("/party-identity/resolve")
    public SessionDetailRes resolvePartyIdentity(
            @Valid @RequestBody com.moonligh.caseanalysis.domain.caseanalysis.req.PartyIdentityResolveReq req) {
        return orchestrator.resolvePartyIdentity(req);
    }

    @PostMapping("/fact-ledger/resolve-conflict")
    public SessionDetailRes resolveFactConflict(@Valid @RequestBody FactLedgerResolveConflictReq req) {
        return orchestrator.resolveFactConflict(req);
    }
}
