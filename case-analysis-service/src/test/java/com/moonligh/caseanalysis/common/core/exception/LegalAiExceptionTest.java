package com.moonligh.caseanalysis.common.core.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class LegalAiExceptionTest {

    @Test
    void carriesErrorCodeAndMessage() {
        LegalAiException ex = new LegalAiException("INPUT_INVALID", "objectKey required");
        assertEquals("INPUT_INVALID", ex.getErrorCode());
        assertEquals("objectKey required", ex.getMessage());
    }

    @Test
    void preservesCause() {
        IllegalStateException cause = new IllegalStateException("minio down");
        LegalAiException ex = new LegalAiException("STORAGE_FAILED", "put failed", cause);
        assertEquals("STORAGE_FAILED", ex.getErrorCode());
        assertSame(cause, ex.getCause());
    }
}
