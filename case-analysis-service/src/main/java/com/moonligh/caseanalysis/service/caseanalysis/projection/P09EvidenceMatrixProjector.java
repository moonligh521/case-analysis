package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P09 and its legacy lists are two views of the same EvidenceMatrix rows. */
@Component
public class P09EvidenceMatrixProjector implements ResultTabProjector {
    public static final Set<String> ASSERTION_FIELDS = Set.of();
    public static final Set<String> QUOTED_FIELDS = Set.of();
    public static final Set<String> NON_ASSERTION_FIELDS =
            Set.of("evidenceRole", "displayName", "name", "purpose");

    @Override
    public ResultProjectionTab tab() {
        return ResultProjectionTab.P09;
    }

    @Override
    public void project(IssueConclusionProjectionContext context, CaseAnalysisResults results) {
        Map<String, EvidenceRef> evidence = new LinkedHashMap<>();
        context.getEvidence().forEach(ref -> evidence.put(ref.getEvidenceId(), ref));
        List<Map<String, Object>> existing = new ArrayList<>();
        List<Map<String, Object>> toCollect = new ArrayList<>();
        Set<String> existingIds = new LinkedHashSet<>();
        for (EvidenceMatrixRow matrix : context.getEvidenceMatrix()) {
            for (String evidenceId : matrix.getEvidenceIds()) {
                existingIds.add(evidenceId);
                existing.add(evidenceRow(context, matrix, evidence.get(evidenceId), evidenceId, "SUPPORTING"));
            }
            for (String evidenceId : matrix.getAdverseEvidenceIds()) {
                existingIds.add(evidenceId);
                existing.add(evidenceRow(context, matrix, evidence.get(evidenceId), evidenceId, "ADVERSE"));
            }
            if (StringUtils.hasText(matrix.getGap())) {
                Map<String, Object> row = matrixRow(context, matrix);
                row.put("canonicalIds", List.of(matrix.getRowId(), matrix.getPropositionId()));
                row.put("name", matrix.getGap());
                row.put("purpose", matrix.getAction());
                row.put("propositionId", matrix.getPropositionId());
                toCollect.add(row);
            }
        }
        CaseAnalysisResults.EvidenceBlock block = new CaseAnalysisResults.EvidenceBlock();
        block.setMatrix(context.getEvidenceMatrix());
        block.setExisting(existing);
        block.setToCollect(toCollect);
        block.setExistingCount(existing.size());
        block.setToCollectCount(toCollect.size());
        block.setSourceIds(existingIds.isEmpty()
                ? ProjectionSupport.sourceIds(ProjectionSupport.sourceRefs(context))
                : existingIds.stream().toList());
        block.setSessionId(context.getSessionId());
        block.setIssueRevision(context.getIssueRevision());
        block.setIssueIds(ProjectionSupport.issueIds(context));
        block.setCanonicalIds(ProjectionSupport.canonicalIds(context));
        block.setSourceRefs(ProjectionSupport.sourceRefs(context));
        results.setEvidence(block);
    }

    private static Map<String, Object> evidenceRow(
            IssueConclusionProjectionContext context,
            EvidenceMatrixRow matrix,
            EvidenceRef ref,
            String evidenceId,
            String role) {
        Map<String, Object> row = matrixRow(context, matrix);
        String displayName = ref != null && StringUtils.hasText(ref.getDisplayName())
                ? ref.getDisplayName()
                : (matrix.getEvidenceDisplayNames() == null
                        ? evidenceId : matrix.getEvidenceDisplayNames().getOrDefault(evidenceId, evidenceId));
        String locator = ref != null && StringUtils.hasText(ref.getLocator())
                ? ref.getLocator()
                : (matrix.getEvidenceLocators() == null
                        ? "" : matrix.getEvidenceLocators().getOrDefault(evidenceId, ""));
        row.put("evidenceId", evidenceId);
        row.put("evidenceRole", role);
        row.put("displayName", displayName);
        row.put("name", displayName);
        row.put("locator", locator);
        row.put("canonicalIds", List.of(matrix.getRowId(), matrix.getPropositionId(), evidenceId));
        row.put("purpose", ("ADVERSE".equals(role) ? "反向关联命题 " : "支持命题 ")
                + matrix.getPropositionId());
        return row;
    }

    private static Map<String, Object> matrixRow(
            IssueConclusionProjectionContext context, EvidenceMatrixRow matrix) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("sessionId", context.getSessionId());
        row.put("issueRevision", context.getIssueRevision());
        row.put("rowId", matrix.getRowId());
        row.put("propositionId", matrix.getPropositionId());
        row.put("canonicalIds", List.of(matrix.getPropositionId()));
        row.put("sourceRefs", ProjectionSupport.ensureRefs(matrix.getSourceRefs(), matrix.getPropositionId()));
        return row;
    }
}
