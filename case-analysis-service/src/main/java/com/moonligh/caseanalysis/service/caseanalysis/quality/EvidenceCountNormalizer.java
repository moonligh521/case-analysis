package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * P09：existingCount / toCollectCount 必须与展示列表同源，禁止沿用模型填写值。
 */
public final class EvidenceCountNormalizer {

    private EvidenceCountNormalizer() {}

    public static void normalize(CaseAnalysisResults.EvidenceBlock evidence) {
        if (evidence == null) {
            return;
        }
        List<Map<String, Object>> existing = sanitizeRows(evidence.getExisting());
        List<Map<String, Object>> toCollect = sanitizeRows(evidence.getToCollect());
        evidence.setExisting(existing);
        evidence.setToCollect(toCollect);
        evidence.setExistingCount(existing.size());
        evidence.setToCollectCount(toCollect.size());
    }

    public static void normalize(CaseAnalysisResults results) {
        if (results != null) {
            normalize(results.getEvidence());
        }
    }

    private static List<Map<String, Object>> sanitizeRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.remove("existingCount");
            copy.remove("toCollectCount");
            out.add(copy);
        }
        return out;
    }
}
