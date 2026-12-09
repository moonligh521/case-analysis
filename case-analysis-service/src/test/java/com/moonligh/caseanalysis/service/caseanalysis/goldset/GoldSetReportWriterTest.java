package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldSetReportWriterTest {
    @TempDir Path temp;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void replacesStaleSuccessWithExplicitFailureReport() throws Exception {
        Path report = temp.resolve("gold report.json");
        Files.writeString(report, "{\"passed\":true}");

        GoldSetReport result = new GoldSetReportWriter(mapper).runAndWrite(report, () -> {
            throw new IllegalStateException("fixture failed");
        });

        JsonNode json = mapper.readTree(report.toFile());
        assertFalse(result.passed());
        assertFalse(json.path("passed").asBoolean(true));
        assertEquals("EVALUATOR_ERROR", json.path("releaseCode").asText());
    }

    @Test
    void writesValidEscapedJsonToUnicodePathWithoutTempResidue() throws Exception {
        Path directory = Files.createDirectories(temp.resolve("报告 目录"));
        Path report = directory.resolve("gold.json");
        GoldSetReport value = new GoldSetReport(
                "1.0", false, false, "EVALUATOR_ERROR", 0, null, List.of("quote=\" slash=\\ newline=\n"));

        new GoldSetReportWriter(mapper).write(report, value);

        assertEquals(value.failures(), mapper.readValue(report.toFile(), GoldSetReport.class).failures());
        try (var files = Files.list(directory)) {
            assertEquals(List.of(report), files.toList());
        }
    }

    @Test
    void pathFailureCannotLeaveOldSuccess() throws Exception {
        Path report = temp.resolve("stale.json");
        Files.writeString(report, "{\"passed\":true}");
        Path impossible = report.resolve("child.json");

        assertThrows(Exception.class, () -> new GoldSetReportWriter(mapper)
                .runAndWrite(impossible, () -> GoldSetReport.evaluatorError(0, new RuntimeException())));
        assertTrue(Files.exists(report));
        assertFalse(Files.exists(impossible));
    }
}
