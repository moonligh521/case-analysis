package com.moonligh.caseanalysis.infra.caeval;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 评测可信度：绿/黄/红（可解释，不另开模型瞎编）。
 */
public final class LawyerEvalTrustResolver {

    public enum Level {
        GREEN,
        YELLOW,
        RED
    }

    private LawyerEvalTrustResolver() {}

    /**
     * @param hardFails 触发硬失败的维度 code
     * @param scores 各维得分
     * @param dims 打分表维度（含 hardFail / maxScore）
     * @param anchorCoverage 有依据锚点的分项占比 0~1；未知传 -1
     */
    public static Result resolve(
            List<String> hardFails,
            Map<String, Object> scores,
            List<Map<String, Object>> dims,
            double anchorCoverage) {
        List<String> signals = new ArrayList<>();
        if (hardFails != null) {
            for (String code : hardFails) {
                if (StringUtils.hasText(code)) {
                    signals.add("硬失败:" + code);
                }
            }
        }
        if (dims != null && scores != null) {
            for (Map<String, Object> d : dims) {
                if (!Boolean.TRUE.equals(asBool(d.get("hardFail")))) {
                    continue;
                }
                String code = String.valueOf(d.get("code"));
                double max = toDouble(d.get("maxScore"), 0);
                double score = toDouble(scores.get(code), max);
                if (max > 0 && score <= 0) {
                    if (hardFails == null || !hardFails.contains(code)) {
                        signals.add("硬失败项零分:" + code);
                    }
                }
            }
        }
        boolean red = signals.stream().anyMatch(s -> s.startsWith("硬失败"));
        if (red) {
            return new Result(Level.RED, signals);
        }
        if (anchorCoverage >= 0 && anchorCoverage < 0.4) {
            signals.add("依据锚点覆盖不足");
        }
        if (anchorCoverage >= 0 && anchorCoverage < 0.7) {
            signals.add("部分分项无锚点");
            return new Result(Level.YELLOW, signals);
        }
        if (signals.isEmpty()) {
            signals.add("无硬失败");
        }
        return new Result(Level.GREEN, signals);
    }

    /** 从 AI 返回的 itemAnchors 覆盖率 */
    public static double anchorCoverage(Map<String, Object> itemAnchors, int dimCount) {
        if (dimCount <= 0 || itemAnchors == null || itemAnchors.isEmpty()) {
            return -1;
        }
        int hit = 0;
        for (Object v : itemAnchors.values()) {
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                hit++;
            }
        }
        return (double) hit / dimCount;
    }

    public record Result(Level level, List<String> signals) {}

    private static boolean asBool(Object o) {
        if (o instanceof Boolean b) {
            return b;
        }
        return "true".equalsIgnoreCase(String.valueOf(o));
    }

    private static double toDouble(Object o, double def) {
        if (o == null) {
            return def;
        }
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }
}
