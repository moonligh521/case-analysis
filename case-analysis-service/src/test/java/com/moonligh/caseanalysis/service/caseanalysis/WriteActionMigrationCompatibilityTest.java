package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class WriteActionMigrationCompatibilityTest {
    @Test
    void migration80UsesRepeatableInformationSchemaDdlNotUnsupportedIfNotExists() throws Exception {
        Path sql = Path.of("..", "docs", "superpowers", "sql",
                "80-case-analysis-write-action-coordinator.sql").toAbsolutePath().normalize();
        String text = Files.readString(sql);
        assertFalse(text.toUpperCase().contains("ADD COLUMN IF NOT EXISTS"));
        assertTrue(text.contains("information_schema.COLUMNS"));
        assertTrue(text.contains("PREPARE"));
    }
}
