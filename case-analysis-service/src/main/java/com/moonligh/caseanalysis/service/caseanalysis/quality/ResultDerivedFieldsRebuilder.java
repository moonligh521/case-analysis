package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisCitationGate;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * Gate 过滤引用后：正文 scrub 未命中案号、重算样本数/披露文案，避免派生字段与 kept∩hits 不一致。
 */
public final class ResultDerivedFieldsRebuilder {

    private static final Pattern CASE_NO = Pattern.compile(
            "[（(]\\d{4}[）)][\\u4e00-\\u9fa5]{0,12}\\d+号?");
    private static final String HINT_CASE_REF = CaseAnalysisSupport.HINT_CASE_REF;
    private static final int MIN_RELIABLE_CASE_SAMPLE = 2;

    private ResultDerivedFieldsRebuilder() {}

    public static void rebuildAfterCitationFilter(
            CaseAnalysisResults results,
            List<DocumentPanelItem> caseHits,
            List<DocumentPanelItem> statuteHits,
            CitationResolutionService.Resolution resolution,
            CaseGuardResult guard) {
        if (results == null) {
            return;
        }
        dedupeSimilarCasesByHitId(results.getJudgment());
        Set<String> allowedCaseNos = allowedCaseNumbers(results, caseHits);
        int scrubbed = scrubUnboundCaseCitations(results, allowedCaseNos);
        if (scrubbed > 0 && guard != null) {
            addWarn(
                    guard,
                    "CITATION_SCRUBBED",
                    "results.prose",
                    "judgment",
                    "已从正文剔除 " + scrubbed + " 处未绑定本次检索的案号引用",
                    "请仅引用 retrievalEvidence 中的案号");
        }
        detectUnstructuredCitations(results, allowedCaseNos, resolution, guard);
        rebuildJudgment(results.getJudgment(), caseHits, resolution);
        rebuildLawApply(results.getLawApply(), resolution);
        EvidenceCountNormalizer.normalize(results);
    }

    static void rebuildJudgment(
            CaseAnalysisResults.JudgmentBlock judgment,
            List<DocumentPanelItem> caseHits,
            CitationResolutionService.Resolution resolution) {
        if (judgment == null) {
            return;
        }
        List<Map<String, Object>> similar = judgment.getSimilarCases() == null
                ? new ArrayList<>()
                : new ArrayList<>(judgment.getSimilarCases());
        int sample = countUniqueHitSamples(similar, caseHits);
        judgment.setSampleCount(sample);
        judgment.setSupportingFactors(CaseAnalysisCitationGate.stripWinRateList(judgment.getSupportingFactors()));
        judgment.setUnfavorableFactors(CaseAnalysisCitationGate.stripWinRateList(judgment.getUnfavorableFactors()));
        if (sample == 0) {
            judgment.setNote("暂无本次检索命中的类案；不得输出胜诉率、样本统计或法官倾向。");
            judgment.setSampleScope("无");
            judgment.setFilterCriteria("CitationResolution 过滤后无保留类案");
            judgment.setDataGaps("类案样本不足，不得据此预测裁判结果");
            judgment.setSupportingFactors(new ArrayList<>());
            judgment.setUnfavorableFactors(new ArrayList<>());
            return;
        }
        if (sample < MIN_RELIABLE_CASE_SAMPLE) {
            judgment.setNote(HINT_CASE_REF + "；样本数=" + sample + "，样本不足，不得输出胜诉率、概率或法官倾向。");
            judgment.setSampleScope("本次检索命中类案样本不足");
            judgment.setFilterCriteria("双路径检索 + 引用精确命中过滤");
            judgment.setDataGaps("类案样本不足，不得据此预测裁判结果");
            judgment.setSupportingFactors(new ArrayList<>());
            judgment.setUnfavorableFactors(new ArrayList<>());
            return;
        }
        judgment.setNote(HINT_CASE_REF + "；样本数=" + sample + "（本次检索命中，非全库统计）");
        judgment.setSampleScope("以本次检索命中类案为样本，地域/审级随命中结果而定");
        judgment.setFilterCriteria("双路径检索 + 引用精确命中过滤");
        judgment.setDataGaps("非全库抽样；未覆盖全部法院与全部年份");
        if (resolution != null && resolution.removedCaseCount() > 0) {
            judgment.setDataGaps(judgment.getDataGaps()
                    + "；已剔除 " + resolution.removedCaseCount() + " 条未命中检索的类案引用");
        }
        if (judgment.getSupportingFactors() == null || judgment.getSupportingFactors().isEmpty()) {
            judgment.setSupportingFactors(new ArrayList<>(List.of(
                    "类案样本显示验收/实际使用后法院可能支持到期价款（参考，非胜诉率）")));
        }
        if (judgment.getUnfavorableFactors() == null || judgment.getUnfavorableFactors().isEmpty()) {
            judgment.setUnfavorableFactors(new ArrayList<>(List.of(
                    "类案样本亦存在因验收材料缺失而不支持逾期违约金等情形（参考）")));
        }
    }

    static void rebuildLawApply(
            CaseAnalysisResults.LawApplyBlock lawApply, CitationResolutionService.Resolution resolution) {
        if (lawApply == null) {
            return;
        }
        boolean emptyStatutes = lawApply.getStatutes() == null || lawApply.getStatutes().isEmpty();
        boolean emptyCases = lawApply.getCases() == null || lawApply.getCases().isEmpty();
        if (emptyStatutes && emptyCases) {
            lawApply.setEmptyHint("本次检索命中法规/案例经引用过滤后为空，请重新生成法律适用");
        } else if (resolution != null && (resolution.removedStatuteCount() > 0 || resolution.removedCaseCount() > 0)) {
            lawApply.setEmptyHint(null);
        }
    }

    /**
     * scrub 后仍残留未绑定案号 → BLOCK；kept 为空且曾剔除结构化类案 → CITATION_INSUFFICIENT。
     * scrub 成功且仍有可展示类案时，仅 WARN（由调用方写入 CITATION_SCRUBBED）。
     */
    static void detectUnstructuredCitations(
            CaseAnalysisResults results,
            Set<String> allowedCaseNos,
            CitationResolutionService.Resolution resolution,
            CaseGuardResult guard) {
        String prose = collectProse(results);
        if (StringUtils.hasText(prose)) {
            Matcher matcher = CASE_NO.matcher(prose);
            while (matcher.find()) {
                String token = matcher.group().trim();
                if (token.length() < 8) {
                    continue;
                }
                if (!isAllowedCaseNo(token, allowedCaseNos)) {
                    if (guard != null) {
                        P11GuardStatus.addBlock(
                                guard,
                                "UNSTRUCTURED_CITATION",
                                "results.prose",
                                "judgment",
                                "正文中存在未绑定本次检索的案号引用：" + token,
                                "请重新生成裁判预测/法律适用，仅引用 retrievalEvidence 中的案号");
                    }
                    return;
                }
            }
        }
        int keptSamples = results.getJudgment() == null
                ? 0
                : countUniqueHitSamples(results.getJudgment().getSimilarCases(), null);
        if (resolution != null && resolution.removedCaseCount() > 0 && keptSamples == 0 && guard != null) {
            P11GuardStatus.addBlock(
                    guard,
                    "CITATION_INSUFFICIENT",
                    "judgment.similarCases",
                    "judgment",
                    "类案引用过滤后为空，无法支撑裁判预测结论",
                    "请重新生成裁判预测");
        }
    }

    /** 从正文剔除不在 allowed 集合中的案号；返回剔除次数。 */
    static int scrubUnboundCaseCitations(CaseAnalysisResults results, Set<String> allowedCaseNos) {
        int scrubbed = 0;
        if (results.getJudgment() != null) {
            ScrubResult note = scrubText(str(results.getJudgment().getNote()), allowedCaseNos);
            results.getJudgment().setNote(note.text());
            scrubbed += note.count();
            scrubbed += scrubAndReplace(
                    results.getJudgment().getSupportingFactors(),
                    allowedCaseNos,
                    results.getJudgment()::setSupportingFactors);
            scrubbed += scrubAndReplace(
                    results.getJudgment().getUnfavorableFactors(),
                    allowedCaseNos,
                    results.getJudgment()::setUnfavorableFactors);
        }
        if (results.getLawApply() != null) {
            scrubbed += scrubMapFields(results.getLawApply().getStatutes(), allowedCaseNos, "content", "text");
            scrubbed += scrubMapFields(results.getLawApply().getCases(), allowedCaseNos, "summary", "content", "held");
        }
        if (results.getOpinion() != null && results.getOpinion().getSections() != null) {
            for (Map<String, Object> sec : results.getOpinion().getSections()) {
                if (sec == null) {
                    continue;
                }
                for (String key : List.of("body", "content")) {
                    Object v = sec.get(key);
                    if (v instanceof String s) {
                        ScrubResult r = scrubText(s, allowedCaseNos);
                        sec.put(key, r.text());
                        scrubbed += r.count();
                    }
                }
            }
        }
        return scrubbed;
    }

    private static void dedupeSimilarCasesByHitId(CaseAnalysisResults.JudgmentBlock judgment) {
        if (judgment == null || judgment.getSimilarCases() == null || judgment.getSimilarCases().isEmpty()) {
            return;
        }
        Map<String, Map<String, Object>> byHit = new LinkedHashMap<>();
        List<Map<String, Object>> noHit = new ArrayList<>();
        for (Map<String, Object> row : judgment.getSimilarCases()) {
            if (row == null) {
                continue;
            }
            String hitId = str(row.get("retrievalHitId"));
            if (StringUtils.hasText(hitId)) {
                byHit.putIfAbsent(hitId, row);
            } else {
                noHit.add(row);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>(byHit.values());
        out.addAll(noHit);
        judgment.setSimilarCases(out);
    }

    /** 样本数 = 可展示 similarCases 中、能对上本次 caseHits（或自身带 hitId）的唯一 retrievalHitId。 */
    static int countUniqueHitSamples(List<Map<String, Object>> similar, List<DocumentPanelItem> caseHits) {
        if (similar == null || similar.isEmpty()) {
            return 0;
        }
        Set<String> hitIds = new LinkedHashSet<>();
        if (caseHits != null) {
            for (DocumentPanelItem hit : caseHits) {
                if (hit != null && StringUtils.hasText(hit.getRetrievalHitId())) {
                    hitIds.add(hit.getRetrievalHitId().trim());
                }
            }
        }
        Set<String> counted = new LinkedHashSet<>();
        for (Map<String, Object> row : similar) {
            if (row == null) {
                continue;
            }
            String id = str(row.get("retrievalHitId"));
            if (!StringUtils.hasText(id)) {
                continue;
            }
            if (!hitIds.isEmpty() && !hitIds.contains(id)) {
                continue;
            }
            counted.add(id);
        }
        return counted.size();
    }

    private static Set<String> allowedCaseNumbers(
            CaseAnalysisResults results, List<DocumentPanelItem> caseHits) {
        Set<String> out = new LinkedHashSet<>();
        if (results.getJudgment() != null && results.getJudgment().getSimilarCases() != null) {
            for (Map<String, Object> row : results.getJudgment().getSimilarCases()) {
                String no = str(row.get("caseNo"));
                if (StringUtils.hasText(no)) {
                    out.add(no);
                }
            }
        }
        if (results.getLawApply() != null && results.getLawApply().getCases() != null) {
            for (Map<String, Object> row : results.getLawApply().getCases()) {
                String no = str(row.get("caseNo"));
                if (StringUtils.hasText(no)) {
                    out.add(no);
                }
            }
        }
        if (caseHits != null) {
            for (DocumentPanelItem hit : caseHits) {
                if (hit != null && StringUtils.hasText(hit.getCaseNo())) {
                    out.add(hit.getCaseNo().trim());
                }
            }
        }
        return out;
    }

    private static boolean isAllowedCaseNo(String token, Set<String> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return false;
        }
        for (String no : allowed) {
            if (no.contains(token) || token.contains(no)) {
                return true;
            }
        }
        return false;
    }

    /** Jackson / List.of 可能给出不可变列表，禁止 in-place set。 */
    private static int scrubAndReplace(List<String> items, Set<String> allowed, Consumer<List<String>> setter) {
        if (items == null || items.isEmpty()) {
            return 0;
        }
        List<String> next = new ArrayList<>(items.size());
        int scrubbed = 0;
        boolean changed = false;
        for (String item : items) {
            ScrubResult r = scrubText(str(item), allowed);
            next.add(r.text());
            scrubbed += r.count();
            if (!Objects.equals(item, r.text())) {
                changed = true;
            }
        }
        if (changed) {
            setter.accept(next);
        }
        return scrubbed;
    }

    private static int scrubMapFields(List<Map<String, Object>> rows, Set<String> allowed, String... keys) {
        if (rows == null) {
            return 0;
        }
        int scrubbed = 0;
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            for (String k : keys) {
                Object v = row.get(k);
                if (v instanceof String s) {
                    ScrubResult r = scrubText(s, allowed);
                    row.put(k, r.text());
                    scrubbed += r.count();
                }
            }
        }
        return scrubbed;
    }

    private static ScrubResult scrubText(String text, Set<String> allowed) {
        if (!StringUtils.hasText(text)) {
            return new ScrubResult(text == null ? "" : text, 0);
        }
        Matcher matcher = CASE_NO.matcher(text);
        StringBuilder sb = new StringBuilder();
        int scrubbed = 0;
        int last = 0;
        while (matcher.find()) {
            String token = matcher.group().trim();
            sb.append(text, last, matcher.start());
            if (token.length() >= 8 && !isAllowedCaseNo(token, allowed)) {
                scrubbed++;
            } else {
                sb.append(matcher.group());
            }
            last = matcher.end();
        }
        sb.append(text.substring(last));
        return new ScrubResult(sb.toString(), scrubbed);
    }

    private static String collectProse(CaseAnalysisResults results) {
        StringBuilder sb = new StringBuilder();
        if (results.getJudgment() != null) {
            sb.append(str(results.getJudgment().getNote()));
            appendList(sb, results.getJudgment().getSupportingFactors());
            appendList(sb, results.getJudgment().getUnfavorableFactors());
        }
        if (results.getLawApply() != null) {
            appendMaps(sb, results.getLawApply().getStatutes(), "content", "text");
            appendMaps(sb, results.getLawApply().getCases(), "summary", "content", "held");
        }
        if (results.getOpinion() != null && results.getOpinion().getSections() != null) {
            for (Map<String, Object> sec : results.getOpinion().getSections()) {
                if (sec == null) {
                    continue;
                }
                sb.append(str(sec.get("body"))).append(str(sec.get("content")));
            }
        }
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, List<String> items) {
        if (items == null) {
            return;
        }
        for (String s : items) {
            sb.append(str(s));
        }
    }

    private static void appendMaps(StringBuilder sb, List<Map<String, Object>> rows, String... keys) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            for (String k : keys) {
                sb.append(str(row.get(k)));
            }
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static void addWarn(
            CaseGuardResult guard,
            String code,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard.getIssueItems() == null) {
            guard.setIssueItems(new ArrayList<>());
        }
        if (guard.getIssues() == null) {
            guard.setIssues(new ArrayList<>());
        }
        for (CaseGuardIssue it : guard.getIssueItems()) {
            if (it != null && code.equals(it.getCode())) {
                return;
            }
        }
        CaseGuardIssue issue = new CaseGuardIssue(code, "WARN", fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        if (StringUtils.hasText(message) && !guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        P11GuardStatus.apply(guard);
    }

    private record ScrubResult(String text, int count) {}
}
