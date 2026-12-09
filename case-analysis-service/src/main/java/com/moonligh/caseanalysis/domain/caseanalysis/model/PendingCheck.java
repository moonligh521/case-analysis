package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class PendingCheck {
    /** 跨重跑稳定的语义 ID，如 CONTRACT:PROJECT_PAYMENT_97 */
    private String checkId;

    /** DETERMINISTIC_GAP / AI_CANDIDATE / CONFLICT / USER_INPUT_REQUIRED */
    private String kind;

    /** P0 / P1 / P2 */
    private String priority;

    /** PENDING / CONFIRMED / REJECTED / SUPERSEDED */
    private String status;

    /** 给律师看的可操作文案 */
    private String message;

    /** 为什么需要该材料；影响哪一期付款或哪个结论 */
    private String impact;

    /** CONTRACT_PAYMENT / ACCEPTANCE / INVOICE / PAYMENT / QUALITY 等 */
    private String category;

    /** 归并后的业务主题，如 PAYMENT_PROJECT_97、FINAL_ACCEPTANCE。 */
    private String semanticTopic;

    /** 产生该项的原始模型文本，仅审计使用，不直接展示。 */
    private List<String> candidateTexts = new ArrayList<>();

    /** 冲突专属：相斥字段，如 PAYMENT_AMOUNT、ACCEPTANCE_STATUS。 */
    private String conflictField;

    /** 冲突专属：双方相互排斥的已规范化值。 */
    private String leftValue;
    private String rightValue;

    /** 产生时间、确认人、确认说明；用于状态审计。 */
    private String resolvedBy;
    private LocalDateTime resolvedAt;
    private String resolutionNote;

    /** 关联付款期 ID，可为空 */
    private List<String> paymentPhaseIds = new ArrayList<>();

    /** 证据锚点 */
    private List<EvidenceAnchor> anchors = new ArrayList<>();

    /** 产生器，如 AcceptanceEvidenceExtractor、EvidenceCoverageAssessor */
    private String producer;

    /** 是否可由用户在当前页面确认 */
    private Boolean userActionRequired = true;

    /** 合同通用证据主题；历史数据可为空。 */
    private String evidenceTopic;

    /** 该条的产生决策：LEDGER / SCENARIO / COMPLETENESS / AI_ADMISSION / USER。 */
    private String generationSource;

    /** AI 准入拒绝/合并原因，仅审计，不在页面展示。 */
    private String admissionReason;
}
