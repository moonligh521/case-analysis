package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 已确认且产出事实的附件必须进入 P09 已有证据台账，不得遗漏或误标待收集。
 */
@Component
public class AttachmentCoverageGate {

    private final AttachmentLedgerResolver ledgerResolver;

    public AttachmentCoverageGate(AttachmentLedgerResolver ledgerResolver) {
        this.ledgerResolver = ledgerResolver;
    }

    public void enforce(CaseSyncSnapshot sync, CaseAnalysisResults results, CaseGuardResult guard) {
        if (sync == null || results == null || results.getEvidence() == null) {
            return;
        }
        AttachmentConsumptionLedger ledger = ledgerResolver.resolve(sync);
        List<String> missing = new ArrayList<>();
        for (AttachmentConsumptionLedger.Entry entry : ledger.entries()) {
            if (entry == null || !StringUtils.hasText(entry.fileName())) {
                continue;
            }
            if (!"已具备证据".equals(entry.classification()) && !"待核验".equals(entry.classification())) {
                continue;
            }
            if (!listedInExisting(results.getEvidence(), entry)) {
                missing.add(entry.fileName());
            }
        }
        if (!missing.isEmpty()) {
            P11GuardStatus.addBlock(
                    guard,
                    "ATTACHMENT_FACT_LOST",
                    "evidence.existing",
                    "P03",
                    "已确认附件未进入证据台账：" + String.join("、", missing),
                    "请重建材料同步与 P03 后再生成证据清单");
        }
    }

    private static boolean listedInExisting(CaseAnalysisResults.EvidenceBlock evidence, AttachmentConsumptionLedger.Entry entry) {
        if (evidence.getExisting() == null) {
            return false;
        }
        java.util.Set<String> allowed = new java.util.LinkedHashSet<>();
        allowed.add(EvidenceAttachmentGate.normalize(entry.fileName()));
        if (StringUtils.hasText(entry.attachmentId())) {
            allowed.add(entry.attachmentId().trim());
        }
        for (var row : evidence.getExisting()) {
            if (row == null) {
                continue;
            }
            String name = row.get("name") == null ? "" : String.valueOf(row.get("name"));
            String attachmentId = row.get("attachmentId") == null ? "" : String.valueOf(row.get("attachmentId"));
            if (EvidenceAttachmentGate.matchesUpload(name, allowed)
                    || (StringUtils.hasText(attachmentId) && attachmentId.equals(entry.attachmentId()))) {
                return true;
            }
        }
        return false;
    }
}
