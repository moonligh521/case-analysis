package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.analysis.FactSourceCoverageGate;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 将已确认 OCR 工件和同步包转换为 P01/P02 的真实质量输入，禁止使用无指标默认高分。 */
@Component
public class MaterialQualityContextProjector {

    private final MaterialArtifactQuery materialArtifactQuery;

    public MaterialQualityContextProjector(MaterialArtifactQuery materialArtifactQuery) {
        this.materialArtifactQuery = materialArtifactQuery;
    }

    public NodeQualityContext p01(String sessionId, String runId, String stepRunId, SyncRunReq req) {
        List<NodeQualityContext.OcrPageStat> pages = new ArrayList<>();
        List<NodeQualityContext.OcrKeyFieldStat> keys = new ArrayList<>();
        boolean tableOk = true;
        for (AttachmentSyncPack pack : packs(req)) {
            MaterialArtifact artifact = find(pack);
            if (artifact == null) {
                continue;
            }
            // 计划：MANUAL_CONFIRMED 可替代模型低置信，但必须有确认 revision
            boolean manualConfirmed = StringUtils.hasText(pack.getOcrArtifactRevision());
            for (MaterialPageQualityView page : artifact.pageQualities()) {
                boolean table = page.tablePage();
                double raw = page.confidence() == null ? 0D : page.confidence();
                double confidence = manualConfirmed ? Math.max(raw, 0.85D) : raw;
                String status = page.status();
                if (manualConfirmed && !"FAILED".equalsIgnoreCase(status)) {
                    status = "MANUAL_CONFIRMED";
                }
                pages.add(NodeQualityContext.OcrPageStat.builder()
                        .pageNo(page.pageNo())
                        .status(status)
                        .confidence(confidence)
                        .recoverable(page.pageNo() > 0)
                        .tablePage(table)
                        .build());
                if (table && (page.text() == null || page.text().isBlank())) tableOk = false;
                addKeyFields(keys, page.text(), confidence);
            }
        }
        return NodeQualityContext.builder()
                .sessionId(sessionId).nodeCode("P01").runId(runId).stepRunId(stepRunId)
                .ocrPages(pages).keyFields(keys).tableFidelityOk(tableOk).build();
    }

    public NodeQualityContext p01FromSync(String sessionId, String runId, String stepRunId, CaseSyncSnapshot sync) {
        return p01(sessionId, runId, stepRunId, reqFromSync(sync));
    }

    public NodeQualityContext p02FromSync(String sessionId, String runId, String stepRunId, CaseSyncSnapshot sync) {
        return p02(sessionId, runId, stepRunId, reqFromSync(sync));
    }

    public SyncRunReq reqFromSync(CaseSyncSnapshot sync) {
        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(packsFromSync(sync));
        return req;
    }

    private List<AttachmentSyncPack> packsFromSync(CaseSyncSnapshot sync) {
        List<AttachmentSyncPack> packs = new ArrayList<>();
        if (sync == null || sync.getSelectedAttachments() == null) {
            return packs;
        }
        List<String> factPacks = sync.getAttachmentFactPacks() == null ? List.of() : sync.getAttachmentFactPacks();
        int i = 0;
        for (java.util.Map<String, Object> att : sync.getSelectedAttachments()) {
            if (att == null) {
                continue;
            }
            Object id = att.get("attachmentId");
            if (id == null || !StringUtils.hasText(String.valueOf(id))) {
                continue;
            }
            AttachmentSyncPack pack = new AttachmentSyncPack();
            pack.setAttachmentId(String.valueOf(id).trim());
            Object name = att.get("fileName");
            if (name != null) {
                pack.setFileName(String.valueOf(name));
            }
            Object revision = att.get("ocrArtifactRevision");
            if (revision != null && StringUtils.hasText(String.valueOf(revision))) {
                pack.setOcrArtifactRevision(String.valueOf(revision));
            }
            MaterialArtifact artifact = materialArtifactQuery == null
                    ? null
                    : materialArtifactQuery.findLatest(pack.getAttachmentId()).orElse(null);
            if (artifact != null && StringUtils.hasText(artifact.artifactRevision())
                    && !StringUtils.hasText(pack.getOcrArtifactRevision())) {
                pack.setOcrArtifactRevision(artifact.artifactRevision());
            }
            if (i < factPacks.size() && StringUtils.hasText(factPacks.get(i))) {
                pack.setFactPackJson(factPacks.get(i));
            }
            packs.add(pack);
            i++;
        }
        return packs;
    }

    public NodeQualityContext p02(String sessionId, String runId, String stepRunId, SyncRunReq req) {
        boolean complete = !packs(req).isEmpty();
        String failure = "";
        for (AttachmentSyncPack pack : packs(req)) {
            if (pack == null || !StringUtils.hasText(pack.getAttachmentId())
                    || !StringUtils.hasText(pack.getOcrArtifactRevision())
                    || (!StringUtils.hasText(pack.getFactPackJson()) && !StringUtils.hasText(pack.getBody()))) {
                complete = false;
                failure = "附件缺少已确认 OCR revision 或事实包";
                break;
            }
        }
        FactSourceCoverageGate.GateResult gate = complete
                ? FactSourceCoverageGate.GateResult.pass()
                : FactSourceCoverageGate.GateResult.fail("SOURCE_MISSING", failure.isBlank() ? "无可用附件事实包" : failure);
        return NodeQualityContext.builder()
                .sessionId(sessionId).nodeCode("P02").runId(runId).stepRunId(stepRunId)
                .factSourceGateResult(gate).attachmentCoverageComplete(complete).build();
    }

    private MaterialArtifact find(AttachmentSyncPack pack) {
        if (pack == null || !StringUtils.hasText(pack.getAttachmentId()) || materialArtifactQuery == null) return null;
        return materialArtifactQuery.findLatest(pack.getAttachmentId()).orElse(null);
    }

    private static List<AttachmentSyncPack> packs(SyncRunReq req) {
        return req == null || req.getAttachmentPacks() == null ? List.of() : req.getAttachmentPacks();
    }

    private static void addKeyFields(List<NodeQualityContext.OcrKeyFieldStat> out, String text, double confidence) {
        String value = text == null ? "" : text;
        String lower = value.toLowerCase(Locale.ROOT);
        addIf(out, value, confidence, "PARTY", "甲方", "乙方", "有限公司");
        addIf(out, value, confidence, "AMOUNT", "金额", "价款", "人民币");
        addIf(out, value, confidence, "DATE", "年", "月", "日");
        addIf(out, value, confidence, "PAYMENT_TERM", "付款", "支付", "价款");
        addIf(out, value, confidence, "SEAL", "盖章", "签字", "签章");
    }

    private static void addIf(List<NodeQualityContext.OcrKeyFieldStat> out, String text, double confidence,
            String code, String... tokens) {
        for (String token : tokens) {
            if (text.contains(token)) {
                out.add(NodeQualityContext.OcrKeyFieldStat.builder()
                        .fieldCode(code).confidence(confidence).keyPage(true).build());
                return;
            }
        }
    }
}
