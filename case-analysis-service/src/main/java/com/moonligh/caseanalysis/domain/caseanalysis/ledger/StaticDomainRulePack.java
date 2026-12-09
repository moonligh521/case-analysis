package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.util.List;

/** Immutable rule-pack implementation used by resource loading and tests. */
public record StaticDomainRulePack(String code, String version, List<ElementRule> elements)
        implements DomainRulePack {

    public StaticDomainRulePack {
        elements = elements == null ? List.of() : List.copyOf(elements);
    }
}
