package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class GoldSetRegistry {
    private static final int MAX_CASES = 1_000;
    private final List<CaseAnalysisGoldCase> cases;

    public GoldSetRegistry(List<CaseAnalysisGoldCase> cases) {
        List<CaseAnalysisGoldCase> safe = cases == null ? List.of() : List.copyOf(cases);
        if (safe.isEmpty() || safe.size() > MAX_CASES) {
            throw new IllegalArgumentException("Gold case count out of bounds");
        }
        Set<String> ids = new HashSet<>();
        for (CaseAnalysisGoldCase goldCase : safe) {
            if (goldCase == null || !ids.add(goldCase.caseId())) {
                throw new IllegalArgumentException("Duplicate or null Gold case ID");
            }
        }
        this.cases = safe;
    }

    public List<CaseAnalysisGoldCase> cases() {
        return cases;
    }

    public static GoldSetRegistry fromPaths(GoldCaseLoader loader, List<Path> paths) {
        return new GoldSetRegistry(paths.stream().sorted().map(loader::load).toList());
    }

    public static GoldSetRegistry fromClasspath(GoldCaseLoader loader, String root) {
        String index = root + "/index.txt";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(index)) {
            if (in == null) throw new IllegalArgumentException("Missing Gold index: " + index);
            List<CaseAnalysisGoldCase> loaded = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .sorted()
                    .map(line -> loader.loadResource(root + "/" + line))
                    .toList();
            return new GoldSetRegistry(loaded);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Cannot read Gold index: " + index, e);
        }
    }
}
