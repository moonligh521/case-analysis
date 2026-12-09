package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.MaterialSyncPackResolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * draft/save 路径不走 SyncStage，因此在 P03 启动前补评 P01/P02 LOCAL，供 P11 FINAL 复制。
 */
@Component
public class DraftPathP01P02QualityScorer {

    private final MaterialSyncPackResolver materialSyncPackResolver;
    private final MaterialQualityContextProjector projector;
    private final NodeQualityEvaluationService nodeQualityEvaluationService;

    @Autowired
    public DraftPathP01P02QualityScorer(
            MaterialQualityContextProjector projector,
            NodeQualityEvaluationService nodeQualityEvaluationService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            MaterialSyncPackResolver materialSyncPackResolver) {
        this.projector = projector;
        this.nodeQualityEvaluationService = nodeQualityEvaluationService;
        this.materialSyncPackResolver = materialSyncPackResolver;
    }

    public void scoreIfMissing(CaseAnalysisSessionDocument doc) {
        if (doc == null || projector == null || nodeQualityEvaluationService == null) {
            return;
        }
        SyncRunReq req = buildReq(doc);
        if (req.getAttachmentPacks().isEmpty()) {
            return;
        }
        if (!alreadyScored(doc, "P01")) {
            score(doc, "OCR", "P01", runId -> {
                NodeQualityContext c = projector.p01(doc.getSessionId(), doc.getSessionId(), runId, req);
                c.setDoc(doc);
                return c;
            });
        }
        if (!alreadyScored(doc, "P02")) {
            score(doc, "SYNC", "P02", runId -> {
                NodeQualityContext c = projector.p02(doc.getSessionId(), doc.getSessionId(), runId, req);
                c.setDoc(doc);
                return c;
            });
        }
    }

    private SyncRunReq buildReq(CaseAnalysisSessionDocument doc) {
        CaseSyncSnapshot sync = doc.getSync();
        SyncRunReq fromSync = projector.reqFromSync(sync);
        List<AttachmentSyncPack> packs = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (AttachmentSyncPack pack : fromSync.getAttachmentPacks()) {
            if (pack == null || !StringUtils.hasText(pack.getAttachmentId()) || !seen.add(pack.getAttachmentId())) {
                continue;
            }
            packs.add(refresh(pack));
        }
        if (doc.getAttachmentIds() != null) {
            for (String id : doc.getAttachmentIds()) {
                if (!StringUtils.hasText(id) || !seen.add(id.trim())) {
                    continue;
                }
                AttachmentSyncPack pack = new AttachmentSyncPack();
                pack.setAttachmentId(id.trim());
                packs.add(refresh(pack));
            }
        }
        SyncRunReq req = new SyncRunReq();
        req.setSessionId(doc.getSessionId());
        req.setAttachmentPacks(packs);
        return req;
    }

    private AttachmentSyncPack refresh(AttachmentSyncPack pack) {
        if (materialSyncPackResolver == null || pack == null || !StringUtils.hasText(pack.getAttachmentId())) {
            return pack;
        }
        try {
            AttachmentSyncPack latest = materialSyncPackResolver.resolve(pack.getAttachmentId());
            if (latest != null) {
                return latest;
            }
        } catch (RuntimeException ignored) {
            // 确认稿尚未齐备时保留 selectedAttachments 投影，不阻断 P03
        }
        return pack;
    }

    private static boolean alreadyScored(CaseAnalysisSessionDocument doc, String node) {
        if (doc.getNodeRuns() == null) {
            return false;
        }
        for (int i = doc.getNodeRuns().size() - 1; i >= 0; i--) {
            NodeRunRecord run = doc.getNodeRuns().get(i);
            if (run == null || !node.equals(run.getPromptNode())) {
                continue;
            }
            if (run.getQualityScore() != null && run.getQualityScore() >= 85) {
                return true;
            }
        }
        return false;
    }

    private void score(
            CaseAnalysisSessionDocument doc,
            String step,
            String nodeCode,
            Function<String, NodeQualityContext> contextFactory) {
        CaseAnalysisNodeRunSupport.supersedeActive(doc, step);
        String runId = CaseAnalysisNodeRunSupport.start(doc, step, nodeCode, "draft-path");
        try {
            NodeQualityContext context = contextFactory.apply(runId);
            context.setStepRunId(runId);
            NodeQualityReport report = nodeQualityEvaluationService.evaluateAndPersist(context);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("qualityScore", report.getScore());
            meta.put("qualityStatus", report.getStatus() == null ? "" : report.getStatus().name());
            meta.put("qualityPhase", report.getPhase() == null ? "LOCAL" : report.getPhase());
            meta.put("quality", report);
            if (report.passed()) {
                CaseAnalysisNodeRunSupport.succeed(doc, runId, meta);
            } else {
                CaseAnalysisNodeRunSupport.block(doc, runId, "BLOCKED_QUALITY",
                        "node quality failed score=" + report.getScore());
                CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, meta);
            }
        } catch (QualityBlockedException e) {
            CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of(
                    "qualityScore", e.report() == null ? 0 : e.report().getScore(),
                    "quality", e.report() == null ? Map.of() : e.report()));
        } catch (RuntimeException e) {
            CaseAnalysisNodeRunSupport.fail(doc, runId, "QUALITY_EVALUATION_FAILED", e.getMessage());
        }
    }
}
