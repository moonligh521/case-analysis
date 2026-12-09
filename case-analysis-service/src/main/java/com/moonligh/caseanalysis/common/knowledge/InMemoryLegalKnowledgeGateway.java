package com.moonligh.caseanalysis.common.knowledge;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 进程内知识网关，供契约测试使用。 */
public final class InMemoryLegalKnowledgeGateway implements LegalKnowledgeGateway {

    private final CopyOnWriteArrayList<StatuteHit> statutes = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<CaseHit> cases = new CopyOnWriteArrayList<>();

    public void addStatute(StatuteHit hit) {
        if (hit != null) {
            statutes.add(hit);
        }
    }

    public void addCase(CaseHit hit) {
        if (hit != null) {
            cases.add(hit);
        }
    }

    @Override
    public KnowledgeSnapshot search(KnowledgeQuery query) {
        KnowledgeKind kind = query == null || query.kind() == null ? KnowledgeKind.BOTH : query.kind();
        List<StatuteHit> statuteHits = kind == KnowledgeKind.CASE ? List.of() : List.copyOf(statutes);
        List<CaseHit> caseHits = kind == KnowledgeKind.STATUTE ? List.of() : List.copyOf(cases);
        return new KnowledgeSnapshot(new ArrayList<>(statuteHits), new ArrayList<>(caseHits));
    }
}
