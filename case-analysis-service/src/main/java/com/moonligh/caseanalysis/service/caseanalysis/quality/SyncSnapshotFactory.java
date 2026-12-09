package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import java.util.ArrayList;

/**
 * 无模型构建同步快照：用户录入 + 规则附件 digest。
 */
public final class SyncSnapshotFactory {

    private SyncSnapshotFactory() {}

    public static CaseSyncSnapshot fromRequest(SyncRunReq req) {
        CaseSyncSnapshot snap = new CaseSyncSnapshot();
        SyncUserFieldPreserver.apply(snap, req);
        snap.setAttachmentDigest(AttachmentDigestBuilder.build(req));
        ArrayList<String> factPacks = new ArrayList<>();
        ArrayList<String> factPackNames = new ArrayList<>();
        if (req.getAttachmentPacks() != null) {
            for (var pack : req.getAttachmentPacks()) {
                if (pack != null && pack.getFactPackJson() != null && !pack.getFactPackJson().isBlank()) {
                    factPacks.add(pack.getFactPackJson());
                    factPackNames.add(pack.getFileName());
                }
            }
        }
        snap.setAttachmentFactPacks(factPacks);
        snap.setAttachmentFactPackNames(factPackNames);
        if (req.getCaseMaterialFactSet() != null) {
            var set = req.getCaseMaterialFactSet();
            snap.setCaseFactSetId(set.caseFactSetId());
            snap.setCaseReadiness(set.readiness());
            snap.setCaseMissingThemes(set.missingThemes());
            snap.setCaseQualityWarnings(set.warnings());
        }
        return snap;
    }
}
