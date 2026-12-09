package com.moonligh.caseanalysis.service.p01p02;

import java.util.List;

/** 用律师金标准评提取与状态机，材料天然缺失不计入 AI 错误。 */
public final class P01P02GoldSetEvaluator {

    private static final P01P02QualityScorer SCORER = new P01P02QualityScorer();

    private P01P02GoldSetEvaluator() {}

    /** Adapter seam for canonical Gold cases; keeps material runtime types out of case-analysis code. */
    public static MaterialFieldCandidate observedField(
            String fieldType,
            String normalizedValue,
            Integer pageNo,
            String fileName,
            Double confidence,
            String quote) {
        MaterialFieldCandidate candidate = new MaterialFieldCandidate();
        candidate.setFieldTypeCode(fieldType);
        candidate.setNormalizedValue(normalizedValue);
        candidate.setPageNo(pageNo == null ? 0 : pageNo);
        candidate.setFileName(fileName);
        candidate.setConfidence(confidence);
        candidate.setQuote(quote);
        return candidate;
    }

    public static P01P02QualityScorer.ScoreCard score(
            P01P02GoldSet gold, List<MaterialFieldCandidate> extracted, boolean factsProvenFromFileConfirm) {
        List<MaterialFieldCandidate> got = extracted == null ? List.of() : extracted;
        List<P01P02GoldSet.Field> required = gold.fields() == null ? List.of()
                : gold.fields().stream().filter(P01P02GoldSet.Field::presentInMaterial).toList();
        int matched = 0;
        int located = 0;
        int locateNeed = 0;
        int highConfErrors = 0;
        for (P01P02GoldSet.Field exp : required) {
            MaterialFieldCandidate hit = match(got, exp);
            if (hit != null) {
                matched++;
                if (exp.mustLocate()) {
                    locateNeed++;
                    if (located(hit, exp)) {
                        located++;
                    }
                }
            } else if (highConfidenceWrong(got, exp)) {
                highConfErrors++;
            }
        }
        double recall = required.isEmpty() ? 1.0 : (double) matched / required.size();
        double locator = locateNeed == 0 ? 1.0 : (double) located / locateNeed;
        return SCORER.score(P01P02QualityScorer.EvalSample.builder()
                .fieldF1(recall)
                .locatorAccuracy(locator)
                .calibrationScore(highConfErrors == 0 ? 0.9 : 0.4)
                .riskF1(1.0)
                .stateMachineScore(factsProvenFromFileConfirm ? 0.0 : 1.0)
                .highConfidenceErrors(highConfErrors)
                .factUpgradeErrors(factsProvenFromFileConfirm ? 1 : 0)
                .materialCompleteness(gold.materialCompleteness())
                .build());
    }

    /** Boundary-safe canonical Gold adapter: matching stays beside material runtime field types. */
    public static int matchedCount(
            List<P01P02GoldSet.Field> expected, List<MaterialFieldCandidate> extracted) {
        List<MaterialFieldCandidate> got = extracted == null ? List.of() : extracted;
        return (int) (expected == null ? List.<P01P02GoldSet.Field>of() : expected).stream()
                .filter(P01P02GoldSet.Field::presentInMaterial)
                .filter(field -> {
                    MaterialFieldCandidate candidate = match(got, field);
                    return candidate != null && (!field.mustLocate() || located(candidate, field));
                })
                .count();
    }

    private static MaterialFieldCandidate match(List<MaterialFieldCandidate> extracted, P01P02GoldSet.Field exp) {
        for (MaterialFieldCandidate c : extracted) {
            if (c == null || c.getFieldTypeCode() == null || !c.getFieldTypeCode().equals(exp.fieldType())) {
                continue;
            }
            String got = c.getNormalizedValue() == null ? "" : c.getNormalizedValue().replaceAll("[,，\\s]", "");
            String want = exp.normalizedValue() == null ? "" : exp.normalizedValue().replaceAll("[,，\\s]", "");
            if (want.isBlank() || got.contains(want) || want.contains(got)) {
                return c;
            }
        }
        return null;
    }

    private static boolean highConfidenceWrong(List<MaterialFieldCandidate> extracted, P01P02GoldSet.Field exp) {
        for (MaterialFieldCandidate c : extracted) {
            if (c == null || c.getFieldTypeCode() == null || !c.getFieldTypeCode().equals(exp.fieldType())) {
                continue;
            }
            if (c.getConfidence() == null || c.getConfidence() < 0.85) {
                continue;
            }
            String got = c.getNormalizedValue() == null ? "" : c.getNormalizedValue().replaceAll("[,，\\s]", "");
            String want = exp.normalizedValue() == null ? "" : exp.normalizedValue().replaceAll("[,，\\s]", "");
            if (!want.isBlank() && !got.contains(want) && !want.contains(got)) {
                return true;
            }
        }
        return false;
    }

    private static boolean located(MaterialFieldCandidate c, P01P02GoldSet.Field exp) {
        boolean pageOk = exp.pageNo() == null || c.getPageNo() == exp.pageNo();
        boolean fileOk = exp.fileName() == null
                || (c.getFileName() != null && c.getFileName().contains(exp.fileName()));
        return pageOk && fileOk && c.getQuote() != null && !c.getQuote().isBlank();
    }
}
