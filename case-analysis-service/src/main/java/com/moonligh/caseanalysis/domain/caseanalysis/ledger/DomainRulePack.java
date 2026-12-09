package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.util.List;

/** Stable contract for one deterministic P03 rule pack. */
public interface DomainRulePack {
    String code();
    String version();
    List<ElementRule> elements();
}
