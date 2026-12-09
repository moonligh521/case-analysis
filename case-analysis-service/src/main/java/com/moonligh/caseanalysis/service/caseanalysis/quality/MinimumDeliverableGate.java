package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * P06–P10 最小成果：空壳（仅标题/免责声明）必须 BLOCK，不得标 COMPLETED。
 */
@Component
public class MinimumDeliverableGate {

    private static final Pattern FACT_REF = Pattern.compile("fact-[A-Za-z0-9]+|:p\\.\\d+|【材料");
    private static final int OPINION_MIN_CHARS = 180;

    private final OpinionFallback opinionFallback;
    private final ExtendFallback extendFallback;

    public MinimumDeliverableGate(OpinionFallback opinionFallback, ExtendFallback extendFallback) {
        this.opinionFallback = opinionFallback;
        this.extendFallback = extendFallback;
    }

    public void enforce(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            List<DocumentPanelItem> statuteHits,
            List<CaseDisputeItem> disputes,
            CaseGuardResult guard) {
        enforce(results, organize, statuteHits, disputes, guard, false);
    }

    public void enforce(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            List<DocumentPanelItem> statuteHits,
            List<CaseDisputeItem> disputes,
            CaseGuardResult guard,
            boolean immutableProjection) {
        if (results == null) {
            return;
        }
        if (immutableProjection) {
            EvidenceCountNormalizer.normalize(results);
            validateProjection(results, guard);
            return;
        }
        boolean opinionWasShell = isOpinionShell(results.getOpinion(), organize);
        boolean fallbackApplied = opinionFallback.applyIfShell(results, organize, statuteHits);
        extendFallback.applyIfShell(results, organize, disputes);
        EvidenceCountNormalizer.normalize(results);
        // A deterministic, evidence-bound fallback is a deliverable, not an
        // empty shell.  Still surface a rerun issue when the original model
        // output failed, instead of hiding the degradation.
        if ((!fallbackApplied && opinionWasShell) || isOpinionShell(results.getOpinion(), organize)) {
            P11GuardStatus.addBlock(guard, "EMPTY_SHELL", "opinion", "opinion",
                    "法律意见为空壳（仅标题/免责声明或缺少结论、付款期次、依据、法规或行动建议）",
                    "请重新生成法律意见");
        }
        if (results.getLawApply() != null
                && CollectionUtils.isEmpty(results.getLawApply().getStatutes())
                && CollectionUtils.isEmpty(results.getLawApply().getCases())
                && !StringUtils.hasText(results.getLawApply().getEmptyHint())) {
            P11GuardStatus.addBlock(guard, "EMPTY_SHELL", "lawApply", "lawApply",
                    "法律适用缺少法规、案例或暂无数据说明", "请重新生成法律适用");
        }
        if (results.getEvidence() != null
                && CollectionUtils.isEmpty(results.getEvidence().getExisting())
                && CollectionUtils.isEmpty(results.getEvidence().getToCollect())) {
            P11GuardStatus.addBlock(guard, "EMPTY_SHELL", "evidence", "evidence",
                    "证据清单为空", "请重新生成证据清单");
        }
        if (ExtendFallback.isExtendShell(results.getExtend())) {
            P11GuardStatus.addBlock(guard, "EMPTY_SHELL", "extend", "extend",
                    "延展分析为空", "请重新生成延展分析");
        }
    }

    private static void validateProjection(CaseAnalysisResults results, CaseGuardResult guard) {
        fillOpinionProjectionKeys(results);
        fillExtendProjectionKeys(results);
        boolean opinionInvalid = results.getOpinion() == null
                || CollectionUtils.isEmpty(results.getOpinion().getSections())
                || results.getOpinion().getSections().stream().anyMatch(row -> row == null
                        || !hasText(row.get("conclusionType"))
                        || !(row.get("partyArguments") instanceof Map)
                        || !(row.get("conditions") instanceof List));
        boolean extendInvalid = results.getExtend() == null
                || CollectionUtils.isEmpty(results.getExtend().getItems())
                || results.getExtend().getItems().stream().anyMatch(row -> row == null
                        || !hasText(row.get("question"))
                        || !hasText(row.get("answer"))
                        || !hasText(row.get("action")));
        if (opinionInvalid || extendInvalid) {
            P11GuardStatus.addBlock(
                    guard,
                    "PROJECTION_FALLBACK_BLOCKED",
                    opinionInvalid ? "opinion" : "extend",
                    opinionInvalid ? "opinion" : "extend",
                    "当前确定性投影不完整；禁止使用 organize/disputes/hits fallback 重建",
                    "修复对应 projector 后重跑该 Tab");
        }
    }

    private static void fillOpinionProjectionKeys(CaseAnalysisResults results) {
        if (results == null || results.getOpinion() == null || results.getOpinion().getSections() == null) {
            return;
        }
        for (Map<String, Object> row : results.getOpinion().getSections()) {
            if (row == null) {
                continue;
            }
            if (!hasText(row.get("conclusionType"))) {
                row.put("conclusionType", "UNDETERMINED");
            }
            if (!(row.get("partyArguments") instanceof Map)) {
                row.put("partyArguments", new java.util.LinkedHashMap<String, String>());
            }
            if (!(row.get("conditions") instanceof List)) {
                row.put("conditions", new ArrayList<>());
            }
        }
    }

    private static void fillExtendProjectionKeys(CaseAnalysisResults results) {
        if (results == null || results.getExtend() == null || results.getExtend().getItems() == null) {
            return;
        }
        for (Map<String, Object> row : results.getExtend().getItems()) {
            if (row == null) {
                continue;
            }
            if (!hasText(row.get("action"))) {
                row.put("action", "待进一步核实，完成前不新增或改变任何实体结论");
            }
        }
    }

    private static boolean hasText(Object value) {
        return value != null && StringUtils.hasText(String.valueOf(value));
    }

    public static boolean isOpinionShell(CaseAnalysisResults.OpinionBlock opinion, CaseOrganizeSnapshot organize) {
        if (opinion == null) {
            return true;
        }
        String body = bodyOf(opinion);
        String withoutDisclaimer = body.replace(CaseAnalysisResults.AI_DISCLAIMER, "")
                .replace("本结果由AI辅助生成", "")
                .replace("仅供参考", "");
        if (withoutDisclaimer.replaceAll("\\s+", "").length() < OPINION_MIN_CHARS) {
            return true;
        }
        int conclusions = countContains(withoutDisclaimer, "结论", "应当支持", "不应支持", "请求成立", "请求部分成立");
        boolean payment = withoutDisclaimer.contains("3.1") || withoutDisclaimer.contains("付款期")
                || withoutDisclaimer.contains("paymentPhase") || withoutDisclaimer.contains("质保金");
        if (organize != null && organize.getPaymentPhases() != null && !organize.getPaymentPhases().isEmpty()) {
            payment = payment || organize.getPaymentPhases().stream()
                    .anyMatch(p -> p != null && withoutDisclaimer.contains(String.valueOf(p.getPhase())));
        }
        Matcher refs = FACT_REF.matcher(withoutDisclaimer);
        int refCount = 0;
        while (refs.find()) {
            refCount++;
        }
        boolean statute = withoutDisclaimer.contains("《") || withoutDisclaimer.contains("民法典")
                || withoutDisclaimer.contains("合同编") || withoutDisclaimer.contains("法规检索未命中");
        boolean risk = withoutDisclaimer.contains("风险");
        boolean gap = withoutDisclaimer.contains("待补") || withoutDisclaimer.contains("待收集") || withoutDisclaimer.contains("补强");
        boolean action = withoutDisclaimer.contains("建议") || withoutDisclaimer.contains("应当") || withoutDisclaimer.contains("下一步");
        return conclusions < 1 || !payment || refCount < 1 || !statute || !risk || !gap || !action;
    }

    private static String bodyOf(CaseAnalysisResults.OpinionBlock opinion) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(opinion.getTitle())) {
            sb.append(opinion.getTitle());
        }
        if (opinion.getSections() != null) {
            for (Map<String, Object> section : opinion.getSections()) {
                if (section == null) {
                    continue;
                }
                for (String key : List.of("heading", "h", "title", "body", "content")) {
                    Object v = section.get(key);
                    if (v != null) {
                        sb.append(v);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static int countContains(String text, String... tokens) {
        int n = 0;
        for (String t : tokens) {
            if (text.contains(t)) {
                n++;
            }
        }
        return n;
    }
}
