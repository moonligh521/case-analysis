package com.moonligh.caseanalysis.common.ocr;

import java.util.List;
import java.util.Objects;

/**
 * 单次识别的非功能指标。与 service 侧进程内计数器同名但不是 Spring Bean。
 */
public record RecognitionMetrics(
        int pageTotal,
        int pageSuccess,
        int tableCount,
        Double meanConfidence,
        Long elapsedMs,
        boolean cacheHit) {

    public static RecognitionMetrics fromPages(
            List<OcrPage> pages, Integer pageTotal, Integer pageSuccess, Long elapsedMs, boolean cacheHit) {
        List<OcrPage> safe = pages == null ? List.of() : pages;
        int total = pageTotal == null ? safe.size() : pageTotal;
        int success = pageSuccess == null
                ? (int) safe.stream().filter(page -> page.status() == OcrStatus.SUCCEEDED).count()
                : pageSuccess;
        int tables = safe.stream().mapToInt(page -> page.tables().size()).sum();
        List<Double> confidences = safe.stream()
                .map(OcrPage::confidence)
                .filter(Objects::nonNull)
                .toList();
        Double mean = null;
        if (!confidences.isEmpty()) {
            double first = confidences.get(0);
            boolean same = confidences.stream().allMatch(value -> Double.compare(value, first) == 0);
            mean = same ? first : confidences.stream().mapToDouble(Double::doubleValue).average().orElse(first);
        }
        return new RecognitionMetrics(total, success, tables, mean, elapsedMs, cacheHit);
    }
}
