package com.moonligh.caseanalysis.domain.caseanalysis.support;

public record SupportEdge(String authorityId, SupportRelation relation, String note) {

    public SupportEdge {
        authorityId = authorityId == null ? "" : authorityId;
        relation = relation == null ? SupportRelation.SUPPORTS : relation;
        note = note == null ? "" : note;
    }
}
