package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P08 空壳时的确定性降级模板：仅引用已有事实/付款期次/命中法规，不伪造结论。
 */
@Component
public class OpinionFallback {

    public boolean applyIfShell(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            List<DocumentPanelItem> statuteHits) {
        if (results == null || !MinimumDeliverableGate.isOpinionShell(results.getOpinion(), organize)) {
            return false;
        }
        if (organize == null || organize.getPaymentPhases() == null || organize.getPaymentPhases().isEmpty()) {
            return false;
        }
        String statuteRef = firstStatuteRef(statuteHits);
        // A retrieval miss must not turn an otherwise auditable, evidence-bound
        // opinion into an empty result.  It is explicitly labelled pending and
        // P07/P11 will request a law-search rerun.
        if (!StringUtils.hasText(statuteRef)) {
            statuteRef = "本次法规检索未命中可绑定的具体条文（须由 P07 补检）";
        }
        CaseAnalysisResults.OpinionBlock opinion = results.getOpinion();
        if (opinion == null) {
            opinion = new CaseAnalysisResults.OpinionBlock();
            results.setOpinion(opinion);
        }
        opinion.setTitle("法律意见（待补证据）");
        List<Map<String, Object>> sections = new ArrayList<>();
        for (var phase : organize.getPaymentPhases()) {
            if (phase == null || !StringUtils.hasText(phase.getPhase())) continue;
            String amount = StringUtils.hasText(phase.getAmount()) ? phase.getAmount()
                    : (StringUtils.hasText(phase.getRatio()) ? phase.getRatio() : "金额/比例待核");
            String source = StringUtils.hasText(phase.getSource()) ? phase.getSource() : "合同付款条款";
            String condition = StringUtils.hasText(phase.getConditions()) ? phase.getConditions() : "付款触发条件待核";
            String status = StringUtils.hasText(phase.getConditionStatus()) ? phase.getConditionStatus() : "UNPROVEN";
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("heading", "第 " + phase.getPhase() + " 期付款意见（" + amount + "）");
            section.put("body", ("结论：该期付款条件当前状态为 " + status
                    + "，仅可作为待核的分期主张，不认定该期当然到期或应获支持。\n"
                    + "合同条件：" + condition + "。\n"
                    + "材料定位：" + source + "；关联事实："
                    + (phase.getEvidenceFactIds() == null || phase.getEvidenceFactIds().isEmpty() ? "待补 factId" : String.join("、", phase.getEvidenceFactIds())) + "。\n"
                    + "法律依据：" + statuteRef + "。\n"
                    + "待补/风险：应补验收、开票送达、回款或质保届满等与本期条件对应的原件；未补足前不得将该期并入已证实欠款。\n"
                    + "行动建议：按本期条件逐项核验后，再计算可主张金额及违约金起算。"));
            sections.add(section);
        }
        if (sections.isEmpty()) return false;
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("heading", "总体结论与边界");
        summary.put("body", "各期付款请求须独立审查，用户主张的欠付总额仅为待核主张，不能替代付款条件、履行和到期证据。"
                + "\n\n" + CaseAnalysisResults.AI_DISCLAIMER);
        sections.add(summary);
        opinion.setSections(sections);
        return !MinimumDeliverableGate.isOpinionShell(opinion, organize);
    }

    private static String firstStatuteRef(List<DocumentPanelItem> statuteHits) {
        if (statuteHits == null || statuteHits.isEmpty()) {
            return "";
        }
        DocumentPanelItem hit = statuteHits.get(0);
        if (hit == null || !StringUtils.hasText(hit.getName()) || !StringUtils.hasText(hit.getRetrievalHitId())
                || !StringUtils.hasText(hit.getArticleNo()) || isDiscoveryOnly(hit.getName())) {
            return "";
        }
        return "《" + hit.getName() + "》" + hit.getArticleNo().trim();
    }

    private static boolean isDiscoveryOnly(String name) {
        String value = name == null ? "" : name.trim();
        return value.contains("检索结果") || value.contains("北大法宝") || value.contains("工具");
    }

    private static String summarizePhases(CaseOrganizeSnapshot organize) {
        List<String> nos = new ArrayList<>();
        organize.getPaymentPhases().forEach(p -> {
            if (p != null && StringUtils.hasText(p.getPhase())) {
                nos.add(p.getPhase());
            }
        });
        return nos.isEmpty() ? "3.1–3.4" : String.join("、", nos);
    }

    private static String firstPhaseSource(CaseOrganizeSnapshot organize) {
        return organize.getPaymentPhases().stream()
                .filter(p -> p != null && StringUtils.hasText(p.getSource()))
                .map(p -> p.getSource())
                .findFirst()
                .orElse("采购合同.pdf");
    }
}
