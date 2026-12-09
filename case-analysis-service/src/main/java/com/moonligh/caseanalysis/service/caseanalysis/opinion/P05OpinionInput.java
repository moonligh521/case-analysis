package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.FactAnchor;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.PaymentConditionProfile;
import java.util.List;

/** P05 批量阐释入参：仅争点、规则、事实锚点、账本与待核；禁止 OCR 全文与 MCP 结果。 */
public record P05OpinionInput(
        List<CaseDisputeItem> disputes,
        List<ResolvedIssueRule> resolvedRules,
        List<FactAnchor> factAnchors,
        List<PaymentConditionProfile> paymentConditions,
        List<String> pendingCheckIds,
        LegalResearchSnapshot snapshot) {}
