package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 仅修订 issueType、legalQuestion、query、要件与事实 ID。
 * 失败顺序：同上下文重试一次 → 收缩输入重试一次 → 原规则计划 RULE_RECOVERY。
 * <p>正常根治路径不得调用；专项研究请用 {@link com.moonligh.caseanalysis.service.caseanalysis.specialresearch.SpecialResearchQueryDraftFactory}。
 */
@Component
@Deprecated
public class ModelAssistedQueryPlanFactory {

    private static final String SYSTEM = """
            你是法律检索意图编排器。只输出一个 JSON 对象，字段为 issueType、legalQuestion、statuteQuery、caseQuery、requiredLegalElements、factRefs。
            禁止输出胜诉败诉结论、法规条号、案例案号。statuteQuery 最多 8 个规范关键词。factRefs 只能使用输入中已有的事实 ID。
            """;

    private final QueryPlanModelClient modelClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public ModelAssistedQueryPlanFactory(@Autowired(required = false) QueryPlanModelClient modelClient) {
        this(modelClient, new ObjectMapper());
    }

    private ModelAssistedQueryPlanFactory(QueryPlanModelClient modelClient, ObjectMapper objectMapper) {
        this.modelClient = modelClient;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    public LegalRetrievalPlan revise(
            CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, LegalRetrievalPlan rulePlan) {
        if (rulePlan == null) {
            return rulePlan;
        }
        if (modelClient == null) {
            return recover(rulePlan);
        }
        String fullPayload = payload(doc, dispute, rulePlan, false);
        LegalRetrievalPlan first = tryComplete(fullPayload, rulePlan, doc, dispute);
        if (first != null) {
            first.setMode("MODEL_ASSISTED");
            return first;
        }
        LegalRetrievalPlan retry = tryComplete(fullPayload, rulePlan, doc, dispute);
        if (retry != null) {
            retry.setMode("MODEL_ASSISTED");
            return retry;
        }
        LegalRetrievalPlan shrunk = tryComplete(payload(doc, dispute, rulePlan, true), rulePlan, doc, dispute);
        if (shrunk != null) {
            shrunk.setMode("MODEL_ASSISTED");
            return shrunk;
        }
        return recover(rulePlan);
    }

    private LegalRetrievalPlan tryComplete(
            String payload, LegalRetrievalPlan rulePlan, CaseAnalysisSessionDocument doc, CaseDisputeItem dispute) {
        try {
            String raw = modelClient.complete(SYSTEM, payload);
            JsonNode node = objectMapper.readTree(extractJson(raw));
            LegalRetrievalPlan plan = copyRule(rulePlan, dispute);
            if (node.hasNonNull("issueType")) {
                plan.setIssueType(node.get("issueType").asText());
            }
            if (node.hasNonNull("legalQuestion")) {
                plan.setLegalQuestion(node.get("legalQuestion").asText());
            }
            if (node.hasNonNull("statuteQuery")) {
                plan.setStatuteQuery(node.get("statuteQuery").asText());
            }
            if (node.hasNonNull("caseQuery")) {
                plan.setCaseQuery(node.get("caseQuery").asText());
            }
            if (node.has("requiredLegalElements") && node.get("requiredLegalElements").isArray()) {
                List<String> elements = new ArrayList<>();
                node.get("requiredLegalElements").forEach(n -> elements.add(n.asText()));
                plan.setRequiredLegalElements(elements);
            }
            if (node.has("factRefs") && node.get("factRefs").isArray()) {
                List<String> refs = new ArrayList<>();
                node.get("factRefs").forEach(n -> refs.add(n.asText()));
                plan.setFactRefs(refs);
            }
            LegalRetrievalPlanValidator.validate(plan, allowedFactIds(doc, rulePlan));
            return plan;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static LegalRetrievalPlan recover(LegalRetrievalPlan rulePlan) {
        LegalRetrievalPlan recovered = copyRule(rulePlan, null);
        recovered.setMode("RULE_RECOVERY");
        recovered.setValidationStatus("RULE_RECOVERY");
        return recovered;
    }

    private static LegalRetrievalPlan copyRule(LegalRetrievalPlan rulePlan, CaseDisputeItem dispute) {
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        plan.setIssueId(rulePlan.getIssueId());
        plan.setIssueTitle(rulePlan.getIssueTitle());
        plan.setIssueType(rulePlan.getIssueType());
        plan.setLegalQuestion(rulePlan.getLegalQuestion());
        plan.setStatuteQuery(rulePlan.getStatuteQuery());
        plan.setCaseQuery(rulePlan.getCaseQuery());
        plan.setPreferredSources(rulePlan.getPreferredSources() == null ? List.of() : new ArrayList<>(rulePlan.getPreferredSources()));
        plan.setRequiredLegalElements(rulePlan.getRequiredLegalElements() == null
                ? List.of() : new ArrayList<>(rulePlan.getRequiredLegalElements()));
        plan.setFactRefs(rulePlan.getFactRefs() == null ? List.of() : new ArrayList<>(rulePlan.getFactRefs()));
        plan.setNeedsExactArticle(true);
        if (!StringUtils.hasText(plan.getIssueId()) && dispute != null) {
            plan.setIssueId(dispute.getId());
        }
        if (!StringUtils.hasText(plan.getIssueTitle()) && dispute != null) {
            plan.setIssueTitle(dispute.getTitle());
        }
        return plan;
    }

    private static String payload(
            CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, LegalRetrievalPlan rulePlan, boolean shrink) {
        String cause = doc == null || doc.getOrganize() == null ? "" : nullToEmpty(doc.getOrganize().getCauseOfAction());
        String issue = dispute == null ? "" : nullToEmpty(dispute.getTitle());
        List<String> facts = new ArrayList<>();
        if (doc != null && doc.getOrganize() != null && doc.getOrganize().getFacts() != null) {
            int max = shrink ? 2 : 5;
            for (String fact : doc.getOrganize().getFacts()) {
                if (!StringUtils.hasText(fact)) {
                    continue;
                }
                facts.add(fact.trim());
                if (facts.size() >= max) {
                    break;
                }
            }
        }
        return "案由：" + cause
                + "\n争点：" + (shrink && issue.length() > 80 ? issue.substring(0, 80) : issue)
                + "\n决定性事实：" + String.join("；", facts)
                + "\n规则草案：" + nullToEmpty(rulePlan.getIssueType())
                + " | " + nullToEmpty(rulePlan.getStatuteQuery())
                + "\n允许的事实ID：" + String.join(",", allowedFactIds(doc, rulePlan));
    }

    private static List<String> allowedFactIds(CaseAnalysisSessionDocument doc, LegalRetrievalPlan rulePlan) {
        List<String> ids = new ArrayList<>();
        if (rulePlan != null && rulePlan.getFactRefs() != null) {
            ids.addAll(rulePlan.getFactRefs());
        }
        if (doc != null && doc.getOrganize() != null && doc.getOrganize().getFacts() != null) {
            for (String fact : doc.getOrganize().getFacts()) {
                if (!StringUtils.hasText(fact)) {
                    continue;
                }
                String head = fact.trim().split("\\s+", 2)[0];
                if ((head.startsWith("fact-") || head.startsWith("F")) && !ids.contains(head)) {
                    ids.add(head);
                }
            }
        }
        return ids;
    }

    private static String extractJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "{}";
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return raw.substring(start, end + 1);
        }
        return raw;
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}
