package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision;
import com.moonligh.caseanalysis.service.attachment.AttachmentRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 已有梳理结果时的轻量闭环：匹配补证 → 重算 FactClosure/Admission → 刷新图谱 meta。
 * 不重跑 LLM P03。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdmissionClosureRefresh {

    private final EvidenceSupplementPlanner planner;
    private final EvidenceSupplementMatcher matcher;
    private final FactClosureProjector factClosureProjector;
    private final P03AdmissionDecider admissionDecider;
    private final CaseKnowledgeProjector knowledgeProjector;
    private final AttachmentService attachmentService;

    public record RefreshResult(int tasksResolved, String admissionStatus, boolean canRunFullPipeline) {}

    public RefreshResult refresh(CaseAnalysisSessionDocument doc, String newAttachmentId) {
        if (doc == null || doc.getOrganize() == null) {
            return new RefreshResult(0, null, false);
        }
        CaseOrganizeSnapshot snap = doc.getOrganize();
        List<EvidenceSupplementMatcher.AttachmentHint> hints = hintsFor(doc, newAttachmentId);

        planner.plan(doc, snap);
        EvidenceSupplementMatcher.MatchResult match = matcher.matchAndResolve(doc, hints);

        if (factClosureProjector != null && admissionDecider != null && doc.getKnowledgeGraph() != null) {
            var closures = factClosureProjector.project(
                    doc,
                    snap,
                    doc.getKnowledgeGraph().getCompleteness(),
                    doc.getKnowledgeGraph().getFacts());
            P03AdmissionDecision decision = admissionDecider.decide(snap, doc, closures);
            snap.setFactClosures(closures);
            snap.setAdmissionDecision(decision);
            snap.setPipelineMode(decision.getPipelineMode());
            snap.setReadinessCode(decision.getReadinessCode());
            snap.setReadinessMessage(decision.getMessage());
            snap.setCanRunDownstream(decision.isCanRunFullPipeline());
            doc.setAdmissionDecision(decision);
            doc.setPipelineMode(decision.getPipelineMode());
            knowledgeProjector.refreshAdmissionMeta(doc.getKnowledgeGraph(), doc.getSync(), snap);
            if (decision.isCanRunFullPipeline()) {
                PreBlockTerminal.clearIfReady(doc);
                DeliveryQualityMetrics.recordAdmissionReady();
            } else {
                PreBlockTerminal.apply(doc, decision.getReadinessCode());
                DeliveryQualityMetrics.recordAdmissionBlocked(
                        decision.getStatus() == null ? "BLOCKED" : decision.getStatus().name());
            }
        }

        DeliveryQualityMetrics.recordSupplementResolved(match.resolved());
        log.info(
                "AdmissionClosureRefresh sessionId={} newAtt={} resolved={} admission={}",
                doc.getSessionId(),
                newAttachmentId,
                match.resolved(),
                doc.getAdmissionDecision() == null || doc.getAdmissionDecision().getStatus() == null
                        ? null
                        : doc.getAdmissionDecision().getStatus().name());
        String status = doc.getAdmissionDecision() == null || doc.getAdmissionDecision().getStatus() == null
                ? null
                : doc.getAdmissionDecision().getStatus().name();
        boolean can = doc.getAdmissionDecision() != null && doc.getAdmissionDecision().isCanRunFullPipeline();
        return new RefreshResult(match.resolved(), status, can);
    }

    private List<EvidenceSupplementMatcher.AttachmentHint> hintsFor(
            CaseAnalysisSessionDocument doc, String preferId) {
        List<EvidenceSupplementMatcher.AttachmentHint> hints = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        if (StringUtils.hasText(preferId)) {
            ids.add(preferId.trim());
        }
        if (doc.getAttachmentIds() != null) {
            for (String id : doc.getAttachmentIds()) {
                if (StringUtils.hasText(id) && !ids.contains(id.trim())) {
                    ids.add(id.trim());
                }
            }
        }
        for (String id : ids) {
            String name = id;
            try {
                if (attachmentService != null) {
                    name = attachmentService.find(id).map(AttachmentRecord::getFileName).orElse(id);
                }
            } catch (RuntimeException e) {
                log.debug("resolve attachment name failed id={}: {}", id, e.getMessage());
            }
            hints.add(new EvidenceSupplementMatcher.AttachmentHint(id, name));
        }
        return hints;
    }
}
