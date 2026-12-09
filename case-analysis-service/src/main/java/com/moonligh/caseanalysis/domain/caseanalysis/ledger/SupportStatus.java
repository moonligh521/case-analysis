package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

/** Evidential support only; none of these values is a final legal conclusion. */
public enum SupportStatus {
    SUPPORTED,
    PARTIALLY_SUPPORTED,
    CONTESTED,
    UNSUPPORTED,
    NOT_APPLICABLE,
    UNKNOWN
}
