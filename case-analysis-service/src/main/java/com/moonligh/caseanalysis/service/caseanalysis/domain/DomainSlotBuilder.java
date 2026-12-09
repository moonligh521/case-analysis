package com.moonligh.caseanalysis.service.caseanalysis.domain;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.List;

/** Profile 共用的可解释槽位构造器；只引用梳理事实，不自行编造。 */
final class DomainSlotBuilder {
    private DomainSlotBuilder() {}

    static CaseElementSlot slot(String domain, String name, String[] keywords,
                                CaseOrganizeSnapshot snapshot, String impact) {
        CaseElementSlot slot = new CaseElementSlot();
        slot.setDomain(domain);
        slot.setName(name);
        slot.setImpact(impact);
        List<String> refs = new ArrayList<>();
        if (snapshot != null && snapshot.getFacts() != null) {
            for (String fact : snapshot.getFacts()) {
                String lower = fact == null ? "" : fact.toLowerCase();
                for (int i = 1; i < keywords.length; i++) {
                    if (lower.contains(keywords[i].toLowerCase())) {
                        refs.add(fact);
                        break;
                    }
                }
            }
        }
        slot.setFactRefs(refs);
        boolean confirmed = refs.stream().anyMatch(f -> f.startsWith("[用户") || f.startsWith("[文件") || f.startsWith("[材料"));
        slot.setStatus(refs.isEmpty() ? "MISSING" : (confirmed ? "CONFIRMED" : "CLUE"));
        return slot;
    }
}
