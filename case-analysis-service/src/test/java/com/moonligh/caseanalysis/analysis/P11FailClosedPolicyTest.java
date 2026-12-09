package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class P11FailClosedPolicyTest {

    @Test
    void anyBlockYieldsBlockedAndDoesNotDegradeToWarningPass() {
        assertEquals("BLOCKED", P11FailClosedPolicy.status(true, true));
        assertEquals("BLOCKED", P11FailClosedPolicy.status(true, false));
        assertTrue(P11FailClosedPolicy.isBlocked("BLOCKED"));
        assertFalse(P11FailClosedPolicy.isBlocked("PASSED_WITH_WARNINGS"));
        assertFalse(P11FailClosedPolicy.isBlocked("PASSED"));
    }

    @Test
    void warningsDoNotBlock() {
        assertEquals("PASSED_WITH_WARNINGS", P11FailClosedPolicy.status(false, true));
        assertEquals("PASSED", P11FailClosedPolicy.status(false, false));
    }
}
