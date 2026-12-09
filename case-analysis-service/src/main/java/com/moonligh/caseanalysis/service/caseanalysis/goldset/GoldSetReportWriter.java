package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.Supplier;

/** Crash-safe deterministic JSON report publication. */
public final class GoldSetReportWriter {
    private final ObjectMapper mapper;

    public GoldSetReportWriter(ObjectMapper mapper) {
        this.mapper = java.util.Objects.requireNonNull(mapper, "mapper").copy()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    }

    public GoldSetReport runAndWrite(Path target, Supplier<GoldSetReport> run) throws IOException {
        Path normalized = normalize(target);
        Files.deleteIfExists(normalized);
        GoldSetReport report;
        try {
            report = java.util.Objects.requireNonNull(run.get(), "Gold run returned null");
        } catch (RuntimeException error) {
            report = GoldSetReport.evaluatorError(0, error);
        }
        write(normalized, report);
        return report;
    }

    public void write(Path target, GoldSetReport report) throws IOException {
        Path normalized = normalize(target);
        Path parent = normalized.getParent();
        if (parent != null) Files.createDirectories(parent);
        String prefix = "." + normalized.getFileName() + "." + UUID.randomUUID() + ".";
        Path temporary = Files.createTempFile(parent, prefix, ".tmp");
        try {
            byte[] json = (mapper.writeValueAsString(report) + System.lineSeparator())
                    .getBytes(StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(
                    temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.wrap(json);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            try {
                Files.move(temporary, normalized,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, normalized, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path normalize(Path target) {
        if (target == null) throw new IllegalArgumentException("Gold report path is required");
        return target.toAbsolutePath().normalize();
    }
}
