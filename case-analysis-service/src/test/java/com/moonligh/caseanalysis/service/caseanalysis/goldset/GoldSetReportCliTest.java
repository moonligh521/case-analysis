package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Maven/Surefire entry used by scripts/run-gold-set.sh. */
class GoldSetReportCliTest {

    @Test
    void generateDeterministicReport() throws Exception {
        String output = System.getProperty("gold.report");
        boolean temporary = output == null || output.isBlank();
        Path path = temporary
                ? Files.createTempFile("gold-set-report-", ".json")
                : Path.of(output).toAbsolutePath().normalize();
        ObjectMapper mapper = new ObjectMapper();
        GoldSetReport report = new GoldSetReportWriter(mapper).runAndWrite(path, () -> {
            GoldCaseLoader loader = new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper));
            return new GoldSetRunner(new GoldThresholdPolicy())
                    .run(GoldSetRegistry.fromClasspath(loader, "goldset"));
        });
        assertTrue(report.passed(), () -> "Gold engineering gate failed: " + report.failures());
        if (temporary) Files.deleteIfExists(path);
    }
}
