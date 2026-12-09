package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults.EvidenceBlock;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults.ExtendBlock;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults.JudgmentBlock;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults.LawApplyBlock;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults.OpinionBlock;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import java.util.ArrayList;
import java.util.Arrays;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 发布前的唯一引用绑定器。模型返回的 sourceId 只能是当前快照中的 evidenceId；
 * 未命中案例号会从可见文本替换掉，并由调用方将 violations 记为 P11 BLOCK。
 */
public final class ResultEvidenceBinder {
    private static final Pattern CASE_NO = Pattern.compile("[（(][^）)]{2,20}[）)][^，。；、\\s]{2,30}号");
    private ResultEvidenceBinder() { }

    public static List<String> bind(
            CaseAnalysisResults results, EvidenceSnapshot snapshot,
            List<DocumentPanelItem> statuteHits, List<DocumentPanelItem> caseHits) {
        return bind(results, snapshot, statuteHits, caseHits, List.of(), null, null, false);
    }

    public static List<String> bind(
            CaseAnalysisResults results,
            EvidenceSnapshot snapshot,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            List<AuthorityRef> authorityRefs,
            String sessionId,
            String issueRevision,
            boolean immutableProjection) {
        if (results == null || snapshot == null) return List.of("缺少 EvidenceSnapshot");
        Set<String> allowed = new LinkedHashSet<>();
        Set<String> allowedCases = new LinkedHashSet<>();
        for (EvidenceRef ref : snapshot.getEvidence() == null ? List.<EvidenceRef>of() : snapshot.getEvidence()) {
            if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) continue;
            allowed.add(ref.getEvidenceId());
        }
        if (immutableProjection) {
            for (AuthorityRef ref : authorityRefs == null ? List.<AuthorityRef>of() : authorityRefs) {
                if (ref != null
                        && ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED
                        && java.util.Objects.equals(sessionId, ref.getSessionId())
                        && java.util.Objects.equals(issueRevision, ref.getRevision())
                        && StringUtils.hasText(ref.getRetrievalHitId())) {
                    allowed.add(ref.getRetrievalHitId());
                }
            }
            addCanonicalTraceIds(results, allowed);
        }
        for (DocumentPanelItem hit : caseHits == null ? List.<DocumentPanelItem>of() : caseHits) {
            if (hit != null && StringUtils.hasText(hit.getCaseNo())) allowedCases.add(hit.getCaseNo().trim());
        }
        List<String> violations = new ArrayList<>();
        LawApplyBlock law = results.getLawApply();
        law.setSourceIds(filterSourceIds(law.getSourceIds(), allowed, violations, "lawApply.sourceIds"));
        OpinionBlock opinion = results.getOpinion();
        opinion.setSourceIds(filterSourceIds(opinion.getSourceIds(), allowed, violations, "opinion.sourceIds"));
        EvidenceBlock evidence = results.getEvidence();
        evidence.setSourceIds(filterSourceIds(evidence.getSourceIds(), allowed, violations, "evidence.sourceIds"));
        JudgmentBlock judgment = results.getJudgment();
        judgment.setSourceIds(filterSourceIds(judgment.getSourceIds(), allowed, violations, "judgment.sourceIds"));
        ExtendBlock extend = results.getExtend();
        extend.setSourceIds(filterSourceIds(extend.getSourceIds(), allowed, violations, "extend.sourceIds"));
        if (!immutableProjection) {
            // Legacy model path may bind server hits. Current deterministic projection is immutable.
            LawApplyEvidenceBinder.bind(results.getLawApply(), statuteHits);
            scrubCaseNumbersInto(results, allowedCases, violations);
        }
        return violations.stream().distinct().toList();
    }

    /** 确定性投影的 sourceIds 必须保留 Issue/Element/Proposition 闭包，不能按 evidenceId 白名单误删。 */
    private static void addCanonicalTraceIds(CaseAnalysisResults results, Set<String> allowed) {
        addIds(allowed, results.getJudgment().getIssueIds());
        addIds(allowed, results.getJudgment().getCanonicalIds());
        addSourceRefIds(allowed, results.getJudgment().getSourceRefs());
        addIds(allowed, results.getLawApply().getIssueIds());
        addIds(allowed, results.getLawApply().getCanonicalIds());
        addSourceRefIds(allowed, results.getLawApply().getSourceRefs());
        addIds(allowed, results.getOpinion().getIssueIds());
        addIds(allowed, results.getOpinion().getCanonicalIds());
        addSourceRefIds(allowed, results.getOpinion().getSourceRefs());
        addIds(allowed, results.getEvidence().getIssueIds());
        addIds(allowed, results.getEvidence().getCanonicalIds());
        addSourceRefIds(allowed, results.getEvidence().getSourceRefs());
        addIds(allowed, results.getExtend().getIssueIds());
        addIds(allowed, results.getExtend().getCanonicalIds());
        addSourceRefIds(allowed, results.getExtend().getSourceRefs());
    }

    private static void addIds(Set<String> allowed, List<String> values) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                allowed.add(value.trim());
            }
        }
    }

    private static void addSourceRefIds(Set<String> allowed, List<SourceRef> refs) {
        if (refs == null) {
            return;
        }
        for (SourceRef ref : refs) {
            if (ref == null) {
                continue;
            }
            // SourceRef 字段可空；List.of 不允许 null。
            addIds(allowed, Arrays.asList(ref.refId(), ref.factId(), ref.attachmentId()));
        }
    }

    /**
     * 成果 Tab 落库前：仅 scrub 正文中的快照外案号，不改动 sourceIds。
     * 用于避免「先 COMPLETED 再被 P11 BLOCK」；P11 仍走完整 {@link #bind}。
     */
    public static List<String> scrubUnverifiedCaseNumbers(
            CaseAnalysisResults results, List<DocumentPanelItem> caseHits) {
        if (results == null) {
            return List.of();
        }
        Set<String> allowedCases = new LinkedHashSet<>();
        for (DocumentPanelItem hit : caseHits == null ? List.<DocumentPanelItem>of() : caseHits) {
            if (hit != null && StringUtils.hasText(hit.getCaseNo())) {
                allowedCases.add(hit.getCaseNo().trim());
            }
        }
        List<String> violations = new ArrayList<>();
        scrubCaseNumbersInto(results, allowedCases, violations);
        return violations.stream().distinct().toList();
    }

    private static void scrubCaseNumbersInto(
            CaseAnalysisResults results, Set<String> allowedCases, List<String> violations) {
        if (results.getOpinion() != null) {
            results.getOpinion().setSections(
                    scrubListMap(results.getOpinion().getSections(), allowedCases, violations, "opinion.sections"));
        }
        if (results.getEvidence() != null) {
            results.getEvidence().setExisting(
                    scrubListMap(results.getEvidence().getExisting(), allowedCases, violations, "evidence.existing"));
            results.getEvidence().setToCollect(
                    scrubListMap(results.getEvidence().getToCollect(), allowedCases, violations, "evidence.toCollect"));
        }
        if (results.getJudgment() != null) {
            results.getJudgment().setSimilarCases(scrubListMap(
                    results.getJudgment().getSimilarCases(), allowedCases, violations, "judgment.similarCases"));
            if (results.getJudgment().getNote() != null) {
                results.getJudgment().setNote(scrubText(
                        results.getJudgment().getNote(), allowedCases, violations, "judgment.note"));
            }
            results.getJudgment().setSupportingFactors(scrubStringList(
                    results.getJudgment().getSupportingFactors(), allowedCases, violations, "judgment.supportingFactors"));
            results.getJudgment().setUnfavorableFactors(scrubStringList(
                    results.getJudgment().getUnfavorableFactors(), allowedCases, violations, "judgment.unfavorableFactors"));
        }
        if (results.getExtend() != null) {
            results.getExtend().setItems(
                    scrubListMap(results.getExtend().getItems(), allowedCases, violations, "extend.items"));
            results.getExtend().setQuestions(
                    scrubStringList(results.getExtend().getQuestions(), allowedCases, violations, "extend.questions"));
        }
    }

    private static List<String> filterSourceIds(
            List<String> values, Set<String> allowed, List<String> violations, String path) {
        if (values == null || values.isEmpty()) return new ArrayList<>();
        List<String> mutable = new ArrayList<>(values);
        List<String> rejected = mutable.stream().filter(StringUtils::hasText)
                .map(String::trim).filter(value -> !allowed.contains(value)).toList();
        if (!rejected.isEmpty()) violations.add(path + " 包含快照外 evidenceId: " + String.join(",", rejected));
        mutable.removeIf(value -> !StringUtils.hasText(value) || !allowed.contains(value.trim()));
        return mutable;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> scrubListMap(
            List<Map<String, Object>> value, Set<String> allowedCases, List<String> violations, String path) {
        if (value == null || value.isEmpty()) return new ArrayList<>();
        List<Map<String, Object>> out = new ArrayList<>(value.size());
        for (int i = 0; i < value.size(); i++) {
            Object scrubbed = scrubCopy(value.get(i), allowedCases, violations, path + "[" + i + "]");
            if (scrubbed instanceof Map<?, ?> map) out.add((Map<String, Object>) map);
            else out.add(value.get(i));
        }
        return out;
    }

    private static List<String> scrubStringList(
            List<String> value, Set<String> allowedCases, List<String> violations, String path) {
        if (value == null || value.isEmpty()) return new ArrayList<>();
        List<String> out = new ArrayList<>(value.size());
        for (int i = 0; i < value.size(); i++) {
            String text = value.get(i);
            out.add(text == null ? null : scrubText(text, allowedCases, violations, path + "[" + i + "]"));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Object scrubCopy(Object value, Set<String> allowedCases, List<String> violations, String path) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                copy.put(entry.getKey(), scrubCopy(entry.getValue(), allowedCases, violations, path + "." + entry.getKey()));
            }
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                copy.add(scrubCopy(list.get(i), allowedCases, violations, path + "[" + i + "]"));
            }
            return copy;
        }
        if (value instanceof String text) return scrubText(text, allowedCases, violations, path);
        return value;
    }

    private static String scrubText(String value, Set<String> allowedCases, List<String> violations, String path) {
        if (!StringUtils.hasText(value)) return value;
        Matcher matcher = CASE_NO.matcher(value);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String caseNo = matcher.group();
            if (allowedCases.contains(caseNo)) matcher.appendReplacement(out, Matcher.quoteReplacement(caseNo));
            else {
                violations.add(path + " 出现快照外案号: " + caseNo);
                matcher.appendReplacement(out, "[未核验案例已移除]");
            }
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
