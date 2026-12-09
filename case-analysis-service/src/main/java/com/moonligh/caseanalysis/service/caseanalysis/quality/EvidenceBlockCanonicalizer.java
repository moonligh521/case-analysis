package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Produces the sole P09 block consumed by P11, UI and export.  It makes row
 * availability explicit and derives counters only after all system seeding.
 */
@Component
public class EvidenceBlockCanonicalizer {

    public void canonicalize(CaseAnalysisResults results) {
        if (results == null || results.getEvidence() == null) return;
        CaseAnalysisResults.EvidenceBlock block = results.getEvidence();
        if (block.getMatrix() != null && !block.getMatrix().isEmpty()) {
            canonicalizeProjection(block);
            return;
        }
        List<Map<String, Object>> existing = normalize(block.getExisting(), true);
        List<Map<String, Object>> toCollect = normalize(block.getToCollect(), false);
        // A row without a real attachment cannot be upgraded by wording such as
        // “已上传” or “改列已有”. Keep it as a collection request.
        List<Map<String, Object>> keptExisting = new ArrayList<>();
        for (Map<String, Object> row : existing) {
            if (hasRealAttachment(row)) {
                row.put("availability", "UPLOADED");
                row.putIfAbsent("origin", "SYSTEM_ATTACHMENT");
                keptExisting.add(row);
            } else {
                row.put("availability", "TO_COLLECT");
                row.put("origin", "MODEL_COLLECTION");
                String purpose = text(row.get("purpose"));
                row.put("purpose", purpose.replace("（已上传，已改列入已具备证据）", "")
                        + "（未关联真实上传附件，列为待收集）");
                toCollect.add(row);
            }
        }
        block.setExisting(dedupe(keptExisting));
        block.setToCollect(dedupe(toCollect));
        EvidenceCountNormalizer.normalize(block);
    }

    private static void canonicalizeProjection(CaseAnalysisResults.EvidenceBlock block) {
        Map<String, Map<String, Object>> existingByKey = indexProjectionRows(block.getExisting(), true);
        Map<String, Map<String, Object>> collectByKey = indexProjectionRows(block.getToCollect(), false);
        List<Map<String, Object>> existing = new ArrayList<>();
        List<Map<String, Object>> toCollect = new ArrayList<>();
        for (var matrix : block.getMatrix()) {
            if (matrix == null) continue;
            for (String evidenceId : matrix.getEvidenceIds() == null ? List.<String>of() : matrix.getEvidenceIds()) {
                existing.add(rebuildEvidenceRow(existingByKey, matrix, evidenceId, "SUPPORTING"));
            }
            for (String evidenceId : matrix.getAdverseEvidenceIds() == null
                    ? List.<String>of() : matrix.getAdverseEvidenceIds()) {
                existing.add(rebuildEvidenceRow(existingByKey, matrix, evidenceId, "ADVERSE"));
            }
            if (StringUtils.hasText(matrix.getGap())) {
                String key = projectionKey(matrix.getRowId(), matrix.getPropositionId(), "", "");
                Map<String, Object> row = new LinkedHashMap<>(
                        collectByKey.getOrDefault(key, Map.of()));
                row.put("rowId", matrix.getRowId());
                row.put("propositionId", matrix.getPropositionId());
                row.put("sessionId", matrix.getSessionId());
                row.put("issueRevision", matrix.getRevision());
                row.put("canonicalIds", List.of(matrix.getRowId(), matrix.getPropositionId()));
                row.put("sourceRefs", matrix.getSourceRefs());
                row.put("name", matrix.getGap());
                row.putIfAbsent("purpose", matrix.getAction());
                toCollect.add(row);
            }
        }
        block.setExisting(existing);
        block.setToCollect(toCollect);
        EvidenceCountNormalizer.normalize(block);
    }

    private static Map<String, Object> rebuildEvidenceRow(
            Map<String, Map<String, Object>> rows,
            com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow matrix,
            String evidenceId,
            String role) {
        String key = projectionKey(matrix.getRowId(), matrix.getPropositionId(), evidenceId, role);
        Map<String, Object> row = new LinkedHashMap<>(rows.getOrDefault(key, Map.of()));
        Map<String, String> displayNames = matrix.getEvidenceDisplayNames() == null
                ? Map.of() : matrix.getEvidenceDisplayNames();
        Map<String, String> locators = matrix.getEvidenceLocators() == null
                ? Map.of() : matrix.getEvidenceLocators();
        String displayName = displayNames.getOrDefault(evidenceId, evidenceId);
        String fileName = firstSourceFileName(matrix.getSourceRefs());
        String attachmentId = firstSourceAttachmentId(matrix.getSourceRefs());
        row.put("rowId", matrix.getRowId());
        row.put("propositionId", matrix.getPropositionId());
        row.put("evidenceId", evidenceId);
        row.put("evidenceRole", role);
        row.put("sessionId", matrix.getSessionId());
        row.put("issueRevision", matrix.getRevision());
        row.put("canonicalIds", List.of(matrix.getRowId(), matrix.getPropositionId(), evidenceId));
        row.put("sourceRefs", matrix.getSourceRefs() == null ? List.of() : matrix.getSourceRefs());
        row.put("locator", locators.getOrDefault(evidenceId, ""));
        row.put("displayName", displayName);
        if (StringUtils.hasText(fileName)) {
            row.put("name", fileName);
        } else {
            row.putIfAbsent("name", displayName);
        }
        if (StringUtils.hasText(attachmentId)) {
            row.put("attachmentId", attachmentId);
        }
        return row;
    }

    private static String firstSourceFileName(List<com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef> refs) {
        if (refs == null) {
            return "";
        }
        for (var ref : refs) {
            if (ref != null && StringUtils.hasText(ref.fileName())) {
                return ref.fileName();
            }
        }
        return "";
    }

    private static String firstSourceAttachmentId(List<com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef> refs) {
        if (refs == null) {
            return "";
        }
        for (var ref : refs) {
            if (ref != null && StringUtils.hasText(ref.attachmentId())) {
                return ref.attachmentId();
            }
        }
        return "";
    }

    private static Map<String, Map<String, Object>> indexProjectionRows(
            List<Map<String, Object>> rows, boolean includeEvidence) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> row : rows == null ? List.<Map<String, Object>>of() : rows) {
            if (row == null) continue;
            String key = projectionKey(
                    text(row.get("rowId")),
                    text(row.get("propositionId")),
                    includeEvidence ? text(row.get("evidenceId")) : "",
                    includeEvidence ? text(row.get("evidenceRole")) : "");
            out.putIfAbsent(key, new LinkedHashMap<>(row));
        }
        return out;
    }

    private static String projectionKey(
            String rowId, String propositionId, String evidenceId, String evidenceRole) {
        return text(rowId) + "|" + text(propositionId) + "|" + text(evidenceId) + "|" + text(evidenceRole);
    }

    private static List<Map<String, Object>> normalize(List<Map<String, Object>> rows, boolean existing) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) return out;
        for (Map<String, Object> row : rows) {
            if (row == null || !StringUtils.hasText(text(row.get("name")))) continue;
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.remove("existingCount");
            copy.remove("toCollectCount");
            copy.putIfAbsent("origin", existing ? "SYSTEM_ATTACHMENT" : "MODEL_COLLECTION");
            out.add(copy);
        }
        return out;
    }

    private static boolean hasRealAttachment(Map<String, Object> row) {
        String id = text(row.get("attachmentId"));
        if (StringUtils.hasText(id)) return true;
        String origin = text(row.get("origin"));
        // System seeded rows are the only name-only rows trusted as uploads.
        return "SYSTEM_ATTACHMENT".equals(origin) && !text(row.get("name")).contains("补强材料");
    }

    private static List<Map<String, Object>> dedupe(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = text(row.get("attachmentId"));
            if (!StringUtils.hasText(key)) key = EvidenceAttachmentGate.normalize(text(row.get("name")));
            if (StringUtils.hasText(key)) unique.putIfAbsent(key, row);
        }
        return new ArrayList<>(unique.values());
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value).trim(); }
}
