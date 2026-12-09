package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialAttachmentRef;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import java.util.List;
import java.util.ArrayList;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 同步入梳理前的材料门禁：已确认 OCR、整理终态、页段事实覆盖率。
 */
@Component
@RequiredArgsConstructor
public class ConfirmedAttachmentGate {

    private final AttachmentService attachmentService;
    private final MaterialFactQuery materialFactQuery;
    private final CaseAnalysisSyncProperties syncProperties;
    private final MaterialArtifactQuery materialArtifactQuery;

    public void validate(SyncRunReq req) {
        List<AttachmentSyncPack> packs = req == null ? null : req.getAttachmentPacks();
        if (packs == null || packs.isEmpty()) {
            return;
        }
        List<MaterialAttachmentRef> refs = new ArrayList<>();
        List<AttachmentSyncPack> includedPacks = new ArrayList<>();
        for (AttachmentSyncPack pack : packs) {
            if (pack == null || pack.getAttachmentId() == null || pack.getAttachmentId().isBlank()) {
                continue;
            }
            var selection = materialArtifactQuery == null
                    ? com.moonligh.caseanalysis.material.MaterialSelection.related()
                    : materialArtifactQuery.selection(pack.getAttachmentId().trim());
            if (selection != null && selection.excluded()) {
                continue;
            }
            var attachment = attachmentService.find(pack.getAttachmentId().trim())
                    .orElseThrow(() -> new IllegalArgumentException("附件不存在或已失效：" + pack.getAttachmentId()));
            if (syncProperties != null && syncProperties.isMaterialSpiEnabled()) {
                MaterialArtifact artifact = materialArtifactQuery == null
                        ? null
                        : materialArtifactQuery.findLatest(pack.getAttachmentId().trim()).orElse(null);
                if (artifact == null || !artifact.confirmed()) {
                    throw new IllegalArgumentException("请先核对并确认附件 OCR 原文：" + attachment.getFileName());
                }
            } else if (attachment.getUserConfirmedText() == null || attachment.getUserConfirmedText().isBlank()) {
                throw new IllegalArgumentException("请先核对并确认附件 OCR 原文：" + attachment.getFileName());
            }
            String status = attachment.getOrganizeStatus();
            if (!"OK".equals(status) && !"PARTIAL".equals(status)) {
                String reason = attachment.getMessage();
                if ("PENDING".equals(status)) {
                    throw new IllegalArgumentException("附件上下文整理进行中，请稍后再试：" + attachment.getFileName());
                }
                throw new IllegalArgumentException("附件上下文整理未成功（" + (status == null ? "未知状态" : status)
                        + "）：" + attachment.getFileName()
                        + (reason == null || reason.isBlank() ? "" : "；原因：" + reason));
            }
            String coverage = materialFactQuery.coverageStatus(
                    pack.getAttachmentId().trim(), attachment.getOrganizeVersion());
            if (!"EXTRACTED".equals(coverage) && !"EXTRACTED_WITH_WARNING".equals(coverage)
                    && !"COMPLETE".equals(coverage) && !"PARTIAL_ACCEPTED".equals(coverage)) {
                throw new IllegalArgumentException("附件页段事实尚未提取完成，不能进入案情梳理：" + attachment.getFileName()
                        + "；当前页段事实状态=" + (coverage == null ? "NOT_CREATED" : coverage));
            }
            pack.setSource("PAGE_FACTS");
            includedPacks.add(pack);
            refs.add(new MaterialAttachmentRef(pack.getAttachmentId().trim(), attachment.getOrganizeVersion(), attachment.getFileName()));
        }
        req.setAttachmentPacks(includedPacks);
        if (refs.isEmpty()) {
            req.setCaseMaterialFactSet(null);
            return;
        }
        CaseMaterialFactSet caseFacts = materialFactQuery.rebuildCaseFactSet(req.getSessionId(), refs, req.getAnalysisFocus());
        req.setCaseMaterialFactSet(caseFacts);
    }
}
