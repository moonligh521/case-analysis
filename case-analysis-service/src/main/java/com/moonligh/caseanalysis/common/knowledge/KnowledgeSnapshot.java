package com.moonligh.caseanalysis.common.knowledge;

import java.util.List;

/** 一次检索的法规/案例快照。 */
public record KnowledgeSnapshot(List<StatuteHit> statutes, List<CaseHit> cases) {

    public KnowledgeSnapshot {
        statutes = statutes == null ? List.of() : List.copyOf(statutes);
        cases = cases == null ? List.of() : List.copyOf(cases);
    }
}
