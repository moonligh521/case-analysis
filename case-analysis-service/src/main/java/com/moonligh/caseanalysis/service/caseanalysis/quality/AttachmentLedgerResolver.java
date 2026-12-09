package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;
import org.springframework.stereotype.Component;

/** 按 closure 开关选择 AttachmentEvidenceRecord 账本或 legacy digest 账本。 */
@Component
public class AttachmentLedgerResolver {

    private final CaseAnalysisClosureProperties closureProperties;

    public AttachmentLedgerResolver(CaseAnalysisClosureProperties closureProperties) {
        this.closureProperties = closureProperties;
    }

    public AttachmentConsumptionLedger resolve(CaseSyncSnapshot sync) {
        if (closureProperties.isAttachmentEvidenceRecordEnabled()) {
            return AttachmentConsumptionLedger.fromCatalog(new AttachmentEvidenceCatalog().fromSync(sync));
        }
        return AttachmentConsumptionLedger.legacyFrom(sync);
    }
}
