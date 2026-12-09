package com.moonligh.caseanalysis.analysis;

/** 一次候选或已发布的成果版本。sourceFactRevision 在定向重跑期间锁定。 */
public record ResultVersion(
        String sessionId,
        int version,
        String sourceFactRevision,
        String status) {

    public static final String CANDIDATE = "CANDIDATE";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String SUPERSEDED = "SUPERSEDED";
}
