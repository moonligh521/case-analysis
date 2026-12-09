package com.moonligh.caseanalysis.service.p01p02;

import java.util.List;

public interface MaterialConfirmationStore {
    void saveCandidates(String attachmentId, List<MaterialFieldCandidate> candidates);

    List<MaterialFieldCandidate> loadCandidates(String attachmentId);

    void savePageQualities(String attachmentId, List<MaterialPageQuality> qualities);

    List<MaterialPageQuality> loadPageQualities(String attachmentId);

    void appendAudit(MaterialConfirmationAudit audit);

    List<MaterialConfirmationAudit> loadAudits(String attachmentId);
}
