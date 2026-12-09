package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.MaterialSyncPackResolver;
import com.moonligh.caseanalysis.service.caseanalysis.quality.SyncSnapshotFactory;
import com.moonligh.caseanalysis.service.caseanalysis.quality.MaterialQualityContextProjector;
import com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityEvaluationService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityBlockedException;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;

/**
 * 三阶段①：同步案情（Sync）。
 * <p>不再调用 P02 大模型；用户录入原样落库，附件 digest 由规则截断生成，供 P03 使用。
 */
@Component
public class SyncStage implements CaseAnalysisStage {

    private final CaseAnalysisSupport support;
    private final CaseAnalysisSessionRepository repository;
    private final AttachmentService attachmentService;
    private final MaterialSyncPackResolver materialSyncPackResolver;
    private final MaterialQualityContextProjector materialQualityContextProjector;
    private final NodeQualityEvaluationService nodeQualityEvaluationService;
    private final AnalysisRunBudgetFactory budgetFactory;
    private final QualityEnforcementProperties qualityEnforcementProperties;

    @Autowired
    public SyncStage(CaseAnalysisSupport support, CaseAnalysisSessionRepository repository,
            AttachmentService attachmentService,
            ObjectProvider<MaterialSyncPackResolver> materialSyncPackResolver,
            ObjectProvider<MaterialQualityContextProjector> materialQualityContextProjector,
            ObjectProvider<NodeQualityEvaluationService> nodeQualityEvaluationService,
            ObjectProvider<AnalysisRunBudgetFactory> budgetFactory,
            ObjectProvider<QualityEnforcementProperties> qualityEnforcementProperties) {
        this.support = support;
        this.repository = repository;
        this.attachmentService = attachmentService;
        this.materialSyncPackResolver = materialSyncPackResolver == null
                ? null
                : materialSyncPackResolver.getIfAvailable();
        this.materialQualityContextProjector = materialQualityContextProjector == null ? null : materialQualityContextProjector.getIfAvailable();
        this.nodeQualityEvaluationService = nodeQualityEvaluationService == null ? null : nodeQualityEvaluationService.getIfAvailable();
        this.budgetFactory = budgetFactory == null ? null : budgetFactory.getIfAvailable();
        this.qualityEnforcementProperties = qualityEnforcementProperties == null ? null : qualityEnforcementProperties.getIfAvailable();
    }

    public SyncStage(CaseAnalysisSupport support, CaseAnalysisSessionRepository repository,
            AttachmentService attachmentService) {
        this(support, repository, attachmentService, null, null, null, null, null);
    }

    public SyncStage(CaseAnalysisSupport support, CaseAnalysisSessionRepository repository,
            AttachmentService attachmentService,
            ObjectProvider<MaterialSyncPackResolver> materialSyncPackResolver) {
        this(support, repository, attachmentService, materialSyncPackResolver, null, null, null, null);
    }

    public SyncStage(CaseAnalysisSupport support, CaseAnalysisSessionRepository repository) {
        this(support, repository, null, null, null, null, null, null);
    }

    @Override
    public CaseAnalysisStepEnum step() {
        return CaseAnalysisStepEnum.SYNC;
    }

    @Override
    public void run(CaseAnalysisContext ctx) {
        SyncRunReq req = ctx.getSyncReq();
        if (req == null) {
            throw new IllegalArgumentException("同步请求不能为空");
        }
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        try {
            refreshAttachmentPacksFromServer(req);
            ensureMaterialCardsReady(req);
            CaseSyncSnapshot snap = SyncSnapshotFactory.fromRequest(req);
            support.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
            doc.setSync(snap);
            doc.setAttachmentIds(collectAttachmentIds(req));
            doc.setStep(CaseAnalysisStepEnum.SYNC.getCode());
            doc.setErrorMessage(null);
            support.refreshTitle(doc, snap.getSummary());

            if (nodeQualityEvaluationService != null && materialQualityContextProjector != null) {
                String attachmentDigest = attachmentRevisionDigest(req);
                String syncRevision = syncRevisionDigest(req, snap);
                scoreAndClose(
                        doc,
                        "OCR",
                        "P01",
                        "attachments:" + attachmentDigest,
                        runId -> {
                            NodeQualityContext c = materialQualityContextProjector.p01(
                                    doc.getSessionId(), doc.getSessionId(), runId, req);
                            c.setDoc(doc);
                            c.setInputRevision(attachmentDigest);
                            return c;
                        });
                scoreAndClose(
                        doc,
                        "SYNC",
                        "P02",
                        "session:" + syncRevision,
                        runId -> {
                            NodeQualityContext c = materialQualityContextProjector.p02(
                                    doc.getSessionId(), doc.getSessionId(), runId, req);
                            c.setDoc(doc);
                            c.setInputRevision(syncRevision);
                            return c;
                        });
            }
            doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
            QualitySloBridge.startBudgetAfterP02(budgetFactory, doc);
            repository.update(doc);
            CaseAnalysisStepTransitionLog.logSyncCompleted(doc.getSessionId(), req, snap);
        } catch (QualityBlockedException e) {
            doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
            repository.update(doc);
            throw e;
        } catch (RuntimeException e) {
            repository.update(doc);
            throw e;
        } catch (Exception e) {
            repository.update(doc);
            throw new IllegalStateException("同步案情失败：" + e.getMessage(), e);
        }
    }

    NodeQualityReport scoreAndClose(
            CaseAnalysisSessionDocument doc,
            String step,
            String nodeCode,
            String targetRef,
            Function<String, NodeQualityContext> contextFactory) {
        CaseAnalysisNodeRunSupport.supersedeActive(doc, step);
        String runId = CaseAnalysisNodeRunSupport.start(doc, step, nodeCode, targetRef);
        try {
            NodeQualityContext context = contextFactory.apply(runId);
            context.setStepRunId(runId);
            NodeQualityReport report = nodeQualityEvaluationService.evaluateAndPersist(context);
            if (!report.passed()) {
                CaseAnalysisNodeRunSupport.block(
                        doc, runId, QualitySloBridge.BLOCKED_QUALITY, reason(report));
                if (qualityEnforcementProperties != null
                        && qualityEnforcementProperties.mode()
                                == com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementMode.BLOCK) {
                    throw new QualityBlockedException(nodeCode, report);
                }
                return report;
            }
            CaseAnalysisNodeRunSupport.succeed(doc, runId, qualityMeta(report));
            return report;
        } catch (QualityBlockedException e) {
            throw e;
        } catch (RuntimeException e) {
            CaseAnalysisNodeRunSupport.fail(doc, runId, "QUALITY_EVALUATION_FAILED", e.getMessage());
            throw e;
        }
    }

    private static Map<String, Object> qualityMeta(NodeQualityReport report) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("qualityScore", report.getScore());
        meta.put("qualityStatus", report.getStatus() == null ? "" : report.getStatus().name());
        meta.put("qualityPhase", report.getPhase() == null ? "LOCAL" : report.getPhase());
        if (report.getRuleVersion() != null) {
            meta.put("ruleVersion", report.getRuleVersion());
        }
        if (report.getInputRevision() != null) {
            meta.put("inputRevision", report.getInputRevision());
        }
        if (report.getOutputDigest() != null) {
            meta.put("outputDigest", report.getOutputDigest());
        }
        meta.put("quality", report);
        return meta;
    }

    private static String reason(NodeQualityReport report) {
        return "node quality failed score=" + (report == null ? "?" : report.getScore());
    }

    private static String attachmentRevisionDigest(SyncRunReq req) {
        StringBuilder sb = new StringBuilder();
        for (AttachmentSyncPack pack : packs(req)) {
            if (pack == null) {
                continue;
            }
            sb.append(nullToEmpty(pack.getAttachmentId())).append('|')
                    .append(nullToEmpty(pack.getOcrArtifactRevision())).append(';');
        }
        return shortHash(sb.toString());
    }

    private static String syncRevisionDigest(SyncRunReq req, CaseSyncSnapshot snap) {
        String summary = snap == null || snap.getSummary() == null ? "" : snap.getSummary();
        return shortHash(attachmentRevisionDigest(req) + "|" + summary.length() + "|"
                + Integer.toHexString(summary.hashCode()));
    }

    private static List<AttachmentSyncPack> packs(SyncRunReq req) {
        return req == null || req.getAttachmentPacks() == null ? List.of() : req.getAttachmentPacks();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String shortHash(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private void refreshAttachmentPacksFromServer(SyncRunReq req) {
        if (materialSyncPackResolver == null && attachmentService == null) return;
        if (req.getAttachmentPacks() == null) return;
        List<AttachmentSyncPack> refreshed = new ArrayList<>();
        for (var requested : req.getAttachmentPacks()) {
            if (requested == null || !StringUtils.hasText(requested.getAttachmentId())) {
                refreshed.add(requested);
                continue;
            }
            var latest = materialSyncPackResolver != null
                    ? materialSyncPackResolver.resolve(requested.getAttachmentId())
                    : attachmentService.rebuildSyncPack(requested.getAttachmentId());
            if (latest == null || (!StringUtils.hasText(latest.getFactPackJson())
                    && !StringUtils.hasText(latest.getMaterialCardStatus()))) {
                refreshed.add(requested);
            } else {
                refreshed.add(latest);
            }
        }
        req.setAttachmentPacks(refreshed);
    }

    private static void ensureMaterialCardsReady(SyncRunReq req) {
        if (req.getAttachmentPacks() == null) return;
        for (var pack : req.getAttachmentPacks()) {
            if (pack == null) continue;
            String status = pack.getMaterialCardStatus();
            if ("PENDING".equalsIgnoreCase(status) || "STALE".equalsIgnoreCase(status)) {
                throw new IllegalStateException("材料关键信息仍在生成或已失效："
                        + (StringUtils.hasText(pack.getFileName()) ? pack.getFileName() : "附件")
                        + "；请等待材料卡完成后重新同步案情。");
            }
        }
    }

    static List<String> collectAttachmentIds(SyncRunReq req) {
        List<String> ids = new ArrayList<>();
        if (req.getAttachmentPacks() == null) {
            return ids;
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (var pack : req.getAttachmentPacks()) {
            if (pack == null || !StringUtils.hasText(pack.getAttachmentId())) {
                continue;
            }
            String id = pack.getAttachmentId().trim();
            if (seen.add(id)) {
                ids.add(id);
            }
        }
        return ids;
    }
}
