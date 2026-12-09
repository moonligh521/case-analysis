package com.moonligh.caseanalysis.infra.causecatalog;

/**
 * 案由匹配结果。
 */
public record CaseCauseMatch(
        CaseCauseEntry entry,
        double score,
        String strategy) {

    public boolean matched() {
        return entry != null && score > 0;
    }
}
