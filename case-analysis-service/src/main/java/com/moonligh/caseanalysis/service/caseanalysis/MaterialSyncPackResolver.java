package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * analysis 读取 P01 工件的唯一入口：旧路径 rebuildSyncPack，新路径要求已确认 MaterialArtifact。
 * 不调用 MinIO / OCR 引擎。
 */
@Component
public class MaterialSyncPackResolver {

    private static final Logger log = LoggerFactory.getLogger(MaterialSyncPackResolver.class);

    private final CaseAnalysisSyncProperties props;
    private final AttachmentService attachmentService;
    private final MaterialArtifactQuery materialArtifactQuery;

    public MaterialSyncPackResolver(
            CaseAnalysisSyncProperties props,
            AttachmentService attachmentService,
            MaterialArtifactQuery materialArtifactQuery) {
        this.props = props;
        this.attachmentService = attachmentService;
        this.materialArtifactQuery = materialArtifactQuery;
    }

    public AttachmentSyncPack resolve(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            throw new IllegalArgumentException("附件不能为空");
        }
        String id = attachmentId.trim();
        MaterialArtifact artifact = null;
        if (props != null && props.isMaterialSpiEnabled()) {
            artifact = requireConfirmed(id);
        }
        AttachmentSyncPack pack = attachmentService.rebuildSyncPack(id);
        if (pack == null) {
            throw new IllegalArgumentException("附件不存在或已失效：" + id);
        }
        if (artifact != null) {
            pack.setOcrArtifactRevision(artifact.artifactRevision());
        }
        return pack;
    }

    private MaterialArtifact requireConfirmed(String attachmentId) {
        MaterialArtifact artifact = materialArtifactQuery == null
                ? null
                : materialArtifactQuery.findLatest(attachmentId).orElse(null);
        if (artifact == null || !artifact.confirmed()) {
            throw new IllegalArgumentException("请先核对并确认附件 OCR 原文：" + attachmentId);
        }
        return artifact;
    }
}
