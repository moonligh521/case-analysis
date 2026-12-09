package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 绝对化措辞清理 + AI 免责声明补齐（律师 4.4 / 6.3）。
 */
@Component
public class DisclaimerAndWordingGate {

    private static final Pattern ABSOLUTE =
            Pattern.compile("必然胜诉|必定胜诉|肯定胜诉|稳赢|必败无疑|必然败诉|必定败诉|百分百胜诉");

    public void enforce(CaseAnalysisResults results, CaseGuardResult guard) {
        if (results == null) {
            return;
        }
        boolean hit = scrubOpinion(results.getOpinion());
        if (results.getJudgment() != null) {
            results.getJudgment()
                    .setSupportingFactors(scrubList(results.getJudgment().getSupportingFactors()));
            results.getJudgment()
                    .setUnfavorableFactors(scrubList(results.getJudgment().getUnfavorableFactors()));
            if (results.getJudgment().getNote() != null
                    && ABSOLUTE.matcher(results.getJudgment().getNote()).find()) {
                results.getJudgment()
                        .setNote(ABSOLUTE.matcher(results.getJudgment().getNote())
                                .replaceAll("存在不确定性，需结合证据判断"));
                hit = true;
            }
        }
        ensureDisclaimer(results.getOpinion());
        if (hit) {
            // 已自动改写：记 WARN，不因措辞闸失败整次质检（与 EMPTY_PURIFY 保留原成果同级）。
            addIssue(
                    guard,
                    "ABSOLUTE_WORDING",
                    "WARN",
                    "opinion",
                    "opinion",
                    "检出绝对化胜诉/败诉表述，已改写为审慎措辞",
                    "请复核法律意见措辞；如需可重跑意见 Tab");
        }
    }

    private boolean scrubOpinion(CaseAnalysisResults.OpinionBlock opinion) {
        if (opinion == null || opinion.getSections() == null) {
            return false;
        }
        boolean hit = false;
        for (Map<String, Object> section : opinion.getSections()) {
            if (section == null) {
                continue;
            }
            for (String key : List.of("body", "content")) {
                Object v = section.get(key);
                if (v instanceof String s && ABSOLUTE.matcher(s).find()) {
                    section.put(key, ABSOLUTE.matcher(s).replaceAll("存在不确定性，需结合证据判断"));
                    hit = true;
                }
            }
        }
        return hit;
    }

    private static List<String> scrubList(List<String> in) {
        if (in == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String s : in) {
            if (!StringUtils.hasText(s)) {
                continue;
            }
            out.add(ABSOLUTE.matcher(s).replaceAll("存在不确定性，需结合证据判断"));
        }
        return out;
    }

    private static void ensureDisclaimer(CaseAnalysisResults.OpinionBlock opinion) {
        if (opinion == null) {
            return;
        }
        if (opinion.getSections() == null) {
            opinion.setSections(new ArrayList<>());
        } else if (!(opinion.getSections() instanceof ArrayList)) {
            opinion.setSections(new ArrayList<>(opinion.getSections()));
        }
        String all = "";
        for (Map<String, Object> s : opinion.getSections()) {
            if (s != null && s.get("body") instanceof String b) {
                all += b;
            }
        }
        if (all.contains("AI辅助") || all.contains("仅供参考")) {
            return;
        }
        Map<String, Object> foot = new java.util.LinkedHashMap<>();
        foot.put("h", "声明");
        foot.put("body", CaseAnalysisResults.AI_DISCLAIMER);
        opinion.getSections().add(foot);
    }

    private static void addIssue(
            CaseGuardResult guard,
            String code,
            String severity,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard == null) {
            return;
        }
        guard.ensureMutableIssueLists();
        CaseGuardIssue issue = new CaseGuardIssue(code, severity, fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        if (!guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        if ("BLOCK".equalsIgnoreCase(severity)) {
            P11GuardStatus.apply(guard);
            return;
        }
        if (guard.getPassed() == null) {
            guard.setPassed(true);
        }
        if (!"FAILED".equalsIgnoreCase(guard.getStatus())) {
            guard.setStatus("PASSED_WITH_WARNINGS");
        }
    }
}
