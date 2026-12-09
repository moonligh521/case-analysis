package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

/** A proposition's provenance-aware information state; it is not a legal conclusion. */
public enum InformationState {
    MATERIAL_PROVEN,
    USER_STATED,
    LAWYER_CONFIRMED,
    CONTESTED,
    INFERRED,
    MISSING
}
