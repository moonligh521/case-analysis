package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GoldCaseLoader {
    private static final int MAX_CASE_BYTES = 1_000_000;
    private final ObjectMapper mapper;
    private final GoldCaseSchemaValidator validator;

    public GoldCaseLoader(ObjectMapper mapper, GoldCaseSchemaValidator validator) {
        this.mapper = java.util.Objects.requireNonNull(mapper);
        this.validator = java.util.Objects.requireNonNull(validator);
    }

    public CaseAnalysisGoldCase load(Path path) {
        try {
            long size = Files.size(path);
            if (size <= 0 || size > MAX_CASE_BYTES) {
                throw new IllegalArgumentException("Gold case size out of bounds: " + path);
            }
            return parse(Files.readAllBytes(path), path.toString());
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read Gold case: " + path, e);
        }
    }

    public CaseAnalysisGoldCase loadResource(String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new IllegalArgumentException("Missing Gold resource: " + resource);
            byte[] bytes = in.readNBytes(MAX_CASE_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_CASE_BYTES) {
                throw new IllegalArgumentException("Gold resource size out of bounds: " + resource);
            }
            return parse(bytes, resource);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read Gold resource: " + resource, e);
        }
    }

    private CaseAnalysisGoldCase parse(byte[] bytes, String source) throws IOException {
        JsonNode root = mapper.readTree(bytes);
        validator.validate(root);
        CaseAnalysisGoldCase value = mapper.treeToValue(root, CaseAnalysisGoldCase.class);
        validator.validate(value);
        return value;
    }
}
