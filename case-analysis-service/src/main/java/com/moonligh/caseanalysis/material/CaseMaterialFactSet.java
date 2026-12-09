package com.moonligh.caseanalysis.material;

import java.util.List;
import java.util.Map;

/** 多附件归并后的案件级事实集，所有事实必须可回溯到附件页码和 factId。 */
public record CaseMaterialFactSet(
        String caseFactSetId,
        String sessionId,
        String version,
        String readiness,
        List<String> coveredThemes,
        List<String> missingThemes,
        List<String> warnings,
        List<CaseMaterialFact> facts,
        List<CaseMaterialConflict> conflicts) {

    public record CaseMaterialFact(
            String caseFactId,
            String type,
            String normalizedKey,
            Map<String, Object> payload,
            List<EvidenceRef> evidenceRefs) {}

    public record EvidenceRef(
            String attachmentId, String fileName, int pageFrom, int pageTo,
            String factId, String quote, String confidence) {}

    public record CaseMaterialConflict(
            String type, String normalizedKey, List<String> factIds, String reason) {}
}
