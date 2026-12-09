package com.moonligh.caseanalysis.infra.causecatalog;

/**
 * 案由库条目（来自 legal_admin.legal_case_cause 现行民事版本）。
 */
public record CaseCauseEntry(
        long id,
        String code,
        String name,
        String fullPath,
        int levelNo,
        boolean leaf,
        Long parentId) {
}
