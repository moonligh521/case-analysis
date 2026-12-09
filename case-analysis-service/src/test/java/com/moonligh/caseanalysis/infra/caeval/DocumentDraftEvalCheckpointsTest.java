package com.moonligh.caseanalysis.infra.caeval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DocumentDraftEvalCheckpointsTest {

    @Test
    void mapsDocumentTypeToPromptTemplateOcrCheckpoints() {
        assertEquals(11, DocumentDraftEvalCheckpoints.prompt(1));
        assertEquals(17, DocumentDraftEvalCheckpoints.prompt(7));
        assertEquals(18, DocumentDraftEvalCheckpoints.template(1));
        assertEquals(24, DocumentDraftEvalCheckpoints.template(7));
        assertEquals(25, DocumentDraftEvalCheckpoints.ocr(1));
        assertEquals(31, DocumentDraftEvalCheckpoints.ocr(7));
    }

    @Test
    void rejectsUnknownDocumentType() {
        assertNull(DocumentDraftEvalCheckpoints.prompt(0));
        assertNull(DocumentDraftEvalCheckpoints.template(8));
        assertNull(DocumentDraftEvalCheckpoints.ocr(null));
    }

    @Test
    void draftCheckpointsDoNotShareAnalysisSamples() {
        assertFalse(DocumentDraftEvalCheckpoints.useGlobalSample(11));
        assertTrue(DocumentDraftEvalCheckpoints.useGlobalSample(2));
    }
}
