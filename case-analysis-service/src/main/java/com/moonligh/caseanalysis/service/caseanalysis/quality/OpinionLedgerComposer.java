package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 多期付款场景的确定性法律意见：按账本期次生成分节，不调模型。
 * <p>UNPROVEN/CONFLICTED 只写待核与补证，禁止写成已到期或当然支持。
 */
@Component
public class OpinionLedgerComposer {

    public CaseAnalysisResults.OpinionBlock compose(ResultInputSnapshot snapshot) {
        CaseAnalysisResults.OpinionBlock block = new CaseAnalysisResults.OpinionBlock();
        block.setTitle("法律意见（账本期次）");
        List<Map<String, Object>> sections = new ArrayList<>();
        Map<String, String> statuses = new LinkedHashMap<>();

        List<ContractPaymentPhase> phases =
                snapshot == null || snapshot.paymentPhases() == null ? List.of() : snapshot.paymentPhases();
        if (phases.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("heading", "付款条件");
            empty.put("body", "当前账本无付款期次，无法形成分期法律意见；请补合同付款条款后重跑。");
            sections.add(empty);
            block.setSections(sections);
            block.setSourceIds(List.of());
            return block;
        }

        Map<String, Object> statusSection = new LinkedHashMap<>();
        statusSection.put("heading", "paymentConditionStatuses");
        for (ContractPaymentPhase phase : phases) {
            if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                continue;
            }
            String phaseNo = phase.getPhase().trim();
            PaymentConditionStatus st = phase.conditionStatusEnum();
            if (st == null) {
                st = PaymentConditionStatus.UNPROVEN;
            }
            statuses.put(phaseNo, st.name());
            sections.add(phaseSection(phase, st));
        }
        statusSection.put("conditionStatuses", new LinkedHashMap<>(statuses));
        sections.add(0, statusSection);

        block.setSections(sections);
        block.setSourceIds(List.of());
        return block;
    }

    private static Map<String, Object> phaseSection(ContractPaymentPhase phase, PaymentConditionStatus st) {
        Map<String, Object> section = new LinkedHashMap<>();
        String phaseNo = phase.getPhase().trim();
        section.put("heading", "第" + phaseNo + "期付款条件");
        String amount = StringUtils.hasText(phase.getAmount()) ? phase.getAmount().trim() : "（账本未载金额）";
        String ratio = StringUtils.hasText(phase.getRatio()) ? phase.getRatio().trim() : "";
        String clause = StringUtils.hasText(phase.getConditions()) ? phase.getConditions().trim() : "（条款原文未入模，以服务端账本为准）";
        String missing = phase.getMissingEvidenceTypes() == null || phase.getMissingEvidenceTypes().isEmpty()
                ? "见账本 missingEvidenceTypes"
                : String.join("、", phase.getMissingEvidenceTypes());

        String body;
        if (st == PaymentConditionStatus.CONDITION_PROVEN) {
            body = "第" + phaseNo + "期（" + ratio + "，金额 " + amount + "）付款条件状态为 CONDITION_PROVEN。"
                    + "条款要点：" + clause + "。可在已证实范围内论述到期与请求权基础；仍须核对发票、履行异议等程序事项。"
                    + "本意见由服务端账本生成，不替代律师正式意见。";
        } else if (st == PaymentConditionStatus.CLAUSE_CONFIRMED) {
            body = "第" + phaseNo + "期（" + ratio + "，金额 " + amount + "）条款已确认，但条件成就证据不足（CLAUSE_CONFIRMED）。"
                    + "条款要点：" + clause + "。缺失证据类型：" + missing + "。"
                    + "在补证前不得写为已到期或当然支持。本意见由服务端账本生成，不替代律师正式意见。";
        } else if (st == PaymentConditionStatus.CONFLICTED) {
            body = "第" + phaseNo + "期（" + ratio + "，金额 " + amount + "）条件状态为 CONFLICTED。"
                    + "条款要点：" + clause + "。现有材料与条件解释存在冲突或关联性待核；缺失证据类型：" + missing + "。"
                    + "当前只能认定：暂不能确认该期付款条件成就。本意见由服务端账本生成，不替代律师正式意见。";
        } else {
            body = "第" + phaseNo + "期（" + ratio + "，金额 " + amount + "）条件状态为 UNPROVEN。"
                    + "条款要点：" + clause + "。缺失证据类型：" + missing + "。"
                    + "触发条件尚未证明前，仅可作为待核分期主张，不得认定当然到期或当然支持；建议补齐指定证据后重跑核验。"
                    + "本意见由服务端账本生成，不替代律师正式意见。";
        }
        section.put("body", body);
        return section;
    }
}
