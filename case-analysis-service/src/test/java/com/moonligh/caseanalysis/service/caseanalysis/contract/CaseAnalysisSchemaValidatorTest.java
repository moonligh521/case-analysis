package com.moonligh.caseanalysis.service.caseanalysis.contract;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisSchemaValidatorTest {

    private CaseAnalysisSchemaValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CaseAnalysisSchemaValidator(new ObjectMapper());
    }

    @Test
    void acceptsValidP02() {
        String json =
                """
                {"summary":"借款纠纷","analysisFocus":"是否成立","court":"某院","judge":"张三",
                "attachmentDigest":["借条一页"]}
                """;
        assertDoesNotThrow(() -> validator.validate("P02", json, null));
    }

    @Test
    void rejectsMissingRequiredField() {
        String json =
                """
                {"summary":"借款纠纷","analysisFocus":"是否成立","court":"某院","judge":"张三"}
                """;
        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> validator.validate("P02", json, null));
        assertTrue(ex.getMessage().contains("P02"));
        assertTrue(ex.getMessage().contains("attachmentDigest"));
    }

    @Test
    void rejectsWrongType() {
        String json =
                """
                {"summary":"借款纠纷","analysisFocus":"是否成立","court":"某院","judge":"张三",
                "attachmentDigest":"不是数组"}
                """;
        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> validator.validate("P02", json, null));
        assertTrue(ex.getMessage().contains("P02"));
        assertTrue(ex.getMessage().contains("attachmentDigest"));
        assertTrue(ex.getMessage().contains("array"));
    }

    @Test
    void acceptsP10QaItems() {
        String json =
                """
                {"items":[{"question":"能否主张违约金","answer":"需看合同约定"}]}
                """;
        assertDoesNotThrow(() -> validator.validate("P10", json, null));
    }
}
