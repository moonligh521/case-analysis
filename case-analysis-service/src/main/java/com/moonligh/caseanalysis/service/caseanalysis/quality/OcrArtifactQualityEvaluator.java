package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * P01 OCR 工件质量：页覆盖 25 / 关键字段 25 / 表格保真 20 / 置信 15 / 可恢复 15。
 */
@Component
public class OcrArtifactQualityEvaluator implements NodeQualityEvaluator {

    private static final double KEY_FIELD_CONFIDENCE_FLOOR = 0.70;

    @Override
    public String nodeCode() {
        return "P01";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();
        List<NodeQualityContext.OcrPageStat> pages =
                ctx.getOcrPages() == null ? List.of() : ctx.getOcrPages();
        List<NodeQualityContext.OcrKeyFieldStat> keys =
                ctx.getKeyFields() == null ? List.of() : ctx.getKeyFields();

        int pageScore = scorePageCoverage(pages);
        int keyScore = scoreKeyFields(keys, defects);
        int tableScore = scoreTableFidelity(pages, ctx.getTableFidelityOk());
        int confidenceScore = scoreConfidence(pages, keys);
        int recoverScore = scoreRecoverability(pages);

        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("PAGE_COVERAGE", 25, pageScore, "每页成功/失败/人工确认状态"),
                NodeQualityReports.dim("KEY_FIELDS", 25, keyScore, "合同金额/日期/编号/付款/签章"),
                NodeQualityReports.dim("TABLE_FIDELITY", 20, tableScore, "表格行列与合计一致性"),
                NodeQualityReports.dim("SOURCE_CONFIDENCE", 15, confidenceScore, "低置信块标记"),
                NodeQualityReports.dim("RECOVERABILITY", 15, recoverScore, "失败页可单独重跑"));

        int total = pageScore + keyScore + tableScore + confidenceScore + recoverScore;
        // 验收链路不得把缺少 OCR 指标伪装为高质量；离线兼容由调用方显式标 NOT_APPLICABLE。
        if (pages.isEmpty() && keys.isEmpty() && ctx.getTableFidelityOk() == null) {
            defects.add(CriticalDefect.builder().code(CriticalDefectCode.RESULT_TAB_FAILED)
                    .severity("CRITICAL").fieldPath("P01.metrics")
                    .message("P01 缺少 OCR 页/关键字段质量指标")
                    .sourceRefs(List.of()).reRunHint("补齐 OCR 质量统计后重评 P01").build());
            total = 0;
        }
        return NodeQualityReports.finalize(nodeCode(), total, dims, defects, ctx);
    }

    private static int scorePageCoverage(List<NodeQualityContext.OcrPageStat> pages) {
        if (pages.isEmpty()) {
            return 0;
        }
        int ok = 0;
        for (NodeQualityContext.OcrPageStat p : pages) {
            if (p == null) {
                continue;
            }
            String s = p.getStatus() == null ? "" : p.getStatus().trim().toUpperCase();
            if ("SUCCESS".equals(s) || "SUCCEEDED".equals(s) || "FAILED".equals(s) || "MANUAL_CONFIRMED".equals(s)) {
                ok++;
            }
        }
        return (int) Math.round(25.0 * ok / pages.size());
    }

    private static int scoreKeyFields(
            List<NodeQualityContext.OcrKeyFieldStat> keys, List<CriticalDefect> defects) {
        if (keys.isEmpty()) {
            return 0;
        }
        int ok = 0;
        for (NodeQualityContext.OcrKeyFieldStat k : keys) {
            if (k == null) {
                continue;
            }
            if (k.isKeyPage() && k.getConfidence() < KEY_FIELD_CONFIDENCE_FLOOR) {
                defects.add(CriticalDefect.builder()
                        .code(CriticalDefectCode.P01_KEY_FIELD_LOW_CONFIDENCE)
                        .severity("CRITICAL")
                        .fieldPath(k.getFieldCode() == null ? "keyField" : k.getFieldCode())
                        .message("关键字段/页置信度过低，禁止下游标为确认")
                        .sourceRefs(List.of())
                        .reRunHint("重跑该页 OCR 或人工确认后再进入 P02")
                        .build());
            } else if (k.getConfidence() >= KEY_FIELD_CONFIDENCE_FLOOR) {
                ok++;
            }
        }
        return (int) Math.round(25.0 * ok / keys.size());
    }

    private static int scoreTableFidelity(List<NodeQualityContext.OcrPageStat> pages, Boolean okFlag) {
        if (okFlag != null) {
            return okFlag ? 20 : 0;
        }
        boolean anyTable = false;
        for (NodeQualityContext.OcrPageStat p : pages) {
            if (p != null && p.isTablePage()) {
                anyTable = true;
                break;
            }
        }
        return anyTable ? 16 : 20;
    }

    private static int scoreConfidence(
            List<NodeQualityContext.OcrPageStat> pages, List<NodeQualityContext.OcrKeyFieldStat> keys) {
        List<Double> vals = new ArrayList<>();
        for (NodeQualityContext.OcrPageStat p : pages) {
            if (p != null) {
                vals.add(p.getConfidence());
            }
        }
        for (NodeQualityContext.OcrKeyFieldStat k : keys) {
            if (k != null) {
                vals.add(k.getConfidence());
            }
        }
        if (vals.isEmpty()) {
            return 0;
        }
        double avg = vals.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return (int) Math.round(15.0 * Math.max(0, Math.min(1, avg)));
    }

    private static int scoreRecoverability(List<NodeQualityContext.OcrPageStat> pages) {
        int failed = 0;
        int recoverable = 0;
        for (NodeQualityContext.OcrPageStat p : pages) {
            if (p == null) {
                continue;
            }
            String s = p.getStatus() == null ? "" : p.getStatus().trim().toUpperCase();
            if ("FAILED".equals(s)) {
                failed++;
                if (p.isRecoverable()) {
                    recoverable++;
                }
            }
        }
        if (failed == 0) {
            return 15;
        }
        return (int) Math.round(15.0 * recoverable / failed);
    }
}
