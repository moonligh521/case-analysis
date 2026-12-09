package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.Importance;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Deterministically activates P04 issues from the current canonical element ledger. */
@Component
public class IssueCandidateLibrary {
    private static final Map<String, List<String>> CONTRACT_DEPENDENCIES = Map.ofEntries(
            Map.entry("VALIDITY", List.of("FORMATION")),
            Map.entry("PRIMARY_OBLIGATION", List.of("FORMATION", "VALIDITY", "CONTRACT_RELATION")),
            Map.entry("OBLIGATION_TRIGGER", List.of(
                    "PRIMARY_OBLIGATION", "INSPECTION_ACCEPTANCE", "SERVICE_ACCEPTANCE")),
            Map.entry("SERVICE_FEE_TRIGGER", List.of(
                    "PRIMARY_OBLIGATION", "SERVICE_SCOPE", "SERVICE_ACCEPTANCE")),
            Map.entry("PERFORMANCE", List.of("PRIMARY_OBLIGATION", "OBLIGATION_TRIGGER")),
            Map.entry("SERVICE_PERFORMANCE", List.of("SERVICE_SCOPE", "SERVICE_STANDARD")),
            Map.entry("SALE_SUBJECT", List.of("CONTRACT_RELATION")),
            Map.entry("SALE_QUANTITY_QUALITY", List.of("SALE_SUBJECT")),
            Map.entry("SALE_PRICE", List.of("PRIMARY_OBLIGATION")),
            Map.entry("GOODS_DELIVERY", List.of("PRIMARY_OBLIGATION", "SALE_SUBJECT")),
            Map.entry("INSPECTION_ACCEPTANCE", List.of("GOODS_DELIVERY", "SALE_QUANTITY_QUALITY")),
            Map.entry("RISK_TRANSFER", List.of("GOODS_DELIVERY")),
            Map.entry("TITLE_TRANSFER", List.of("GOODS_DELIVERY")),
            Map.entry("QUALITY_OBJECTION_WARRANTY", List.of("INSPECTION_ACCEPTANCE", "SALE_QUANTITY_QUALITY")),
            Map.entry("SERVICE_SCOPE", List.of("CONTRACT_RELATION", "PRIMARY_OBLIGATION")),
            Map.entry("SERVICE_STANDARD", List.of("SERVICE_SCOPE")),
            Map.entry("SERVICE_ACCEPTANCE", List.of("SERVICE_PERFORMANCE")),
            Map.entry("COOPERATION_OBLIGATION", List.of("PRIMARY_OBLIGATION", "SERVICE_SCOPE")),
            Map.entry("DATA_IP_CONFIDENTIALITY", List.of("PRIMARY_OBLIGATION", "SERVICE_SCOPE")),
            Map.entry("BREACH", List.of("PERFORMANCE", "SERVICE_PERFORMANCE", "OBLIGATION_TRIGGER")),
            Map.entry("DEFENCE_EXEMPTION", List.of("BREACH")),
            Map.entry("LOSS", List.of("BREACH")),
            Map.entry("CONTRACT_CAUSATION", List.of("BREACH", "LOSS")),
            Map.entry("LIABILITY_SCOPE", List.of("LOSS", "CONTRACT_CAUSATION")),
            Map.entry("LIMITATION_PROCEDURE", List.of("LIABILITY_SCOPE")));

    private static final Map<String, List<String>> TORT_DEPENDENCIES = Map.ofEntries(
            Map.entry("TORT_ACT", List.of("PROTECTED_INTEREST")),
            Map.entry("RESPONSIBLE_PARTY", List.of("TORT_ACT")),
            Map.entry("ATTRIBUTION_BASIS", List.of("TORT_ACT", "RESPONSIBLE_PARTY")),
            Map.entry("FAULT", List.of("ATTRIBUTION_BASIS")),
            Map.entry("DAMAGE", List.of("TORT_ACT")),
            Map.entry("CAUSATION", List.of("TORT_ACT", "DAMAGE", "RESPONSIBLE_PARTY")),
            Map.entry("MEDICAL_CAUSATION", List.of("TORT_ACT", "DAMAGE", "RESPONSIBLE_PARTY")),
            Map.entry("INJURY_FACT", List.of("TORT_ACT", "DAMAGE")),
            Map.entry("DIAGNOSIS_TREATMENT", List.of("INJURY_FACT")),
            Map.entry("DISABILITY", List.of("INJURY_FACT", "DIAGNOSIS_TREATMENT")),
            Map.entry("MEDICAL_EXPENSE", List.of("DAMAGE", "INJURY_FACT", "DIAGNOSIS_TREATMENT")),
            Map.entry("LOST_INCOME", List.of("DAMAGE", "INJURY_FACT")),
            Map.entry("NURSING_NUTRITION", List.of("DAMAGE", "DIAGNOSIS_TREATMENT")),
            Map.entry("DEPENDENT_DEATH_EXPENSE", List.of("DAMAGE", "INJURY_FACT")),
            Map.entry("MANAGEMENT_DUTY", List.of("RESPONSIBLE_PARTY", "ATTRIBUTION_BASIS")),
            Map.entry("DANGEROUS_CONDITION", List.of("TORT_ACT", "MANAGEMENT_DUTY")),
            Map.entry("WARNING_PROTECTION", List.of("MANAGEMENT_DUTY", "DANGEROUS_CONDITION")),
            Map.entry("JOINT_VICARIOUS_LIABILITY", List.of("RESPONSIBLE_PARTY", "ATTRIBUTION_BASIS")),
            Map.entry("MITIGATION_EXEMPTION", List.of("CAUSATION")),
            Map.entry("LOSS_ITEMS", List.of("DAMAGE", "CAUSATION")),
            Map.entry("COMPENSATION_SCOPE", List.of("LOSS_ITEMS", "CAUSATION")),
            Map.entry("TORT_LIMITATION", List.of("COMPENSATION_SCOPE")));

    public List<AnalysisIssue> activate(
            List<AnalysisElement> elements, String sessionId, String revision) {
        Map<String, AnalysisElement> byCode = new LinkedHashMap<>();
        for (AnalysisElement element : elements == null ? List.<AnalysisElement>of() : elements) {
            if (element != null && element.getElementCode() != null) {
                byCode.putIfAbsent(element.getElementCode(), element);
            }
        }
        Set<String> activeCodes = new LinkedHashSet<>();
        for (AnalysisElement element : byCode.values()) {
            if (isMeaningful(element)) {
                activeCodes.add(element.getElementCode());
            }
        }
        Set<String> foundations = new LinkedHashSet<>();
        boolean changed;
        do {
            changed = false;
            for (String code : new ArrayList<>(activeCodes)) {
                for (String dependency : dependencies(byCode.get(code))) {
                    if (byCode.containsKey(dependency)
                            && activeCodes.add(dependency)) {
                        foundations.add(dependency);
                        changed = true;
                    }
                }
            }
        } while (changed);

        Map<String, AnalysisIssue> issueByCode = new LinkedHashMap<>();
        Instant now = Instant.now();
        for (AnalysisElement element : byCode.values()) {
            if (!activeCodes.contains(element.getElementCode())) {
                continue;
            }
            AnalysisIssue issue = new AnalysisIssue();
            issue.setIssueId(stableId(sessionId, revision, element.getElementId()));
            issue.setTitle(questionTitle(element.getName()));
            issue.setDomain(element.getDomain());
            issue.setScenarioCode(element.getScenarioCode());
            issue.setElementCodes(List.of(element.getElementCode()));
            issue.setRole(foundations.contains(element.getElementCode())
                    && !isMeaningful(element)
                    ? AnalysisIssue.Role.FOUNDATIONAL
                    : role(element.getElementCode()));
            issue.setDecisionImpact(impact(element.getImportance()));
            issue.setElementIds(List.of(element.getElementId()));
            issue.setFactIds(factIds(element));
            issue.setStatus(AnalysisIssue.Status.ACTIVE);
            issue.setSessionId(sessionId);
            issue.setRevision(revision);
            issue.setCreatedAt(now);
            issue.setSourceRefs(new ArrayList<>(element.getSourceRefs()));
            issueByCode.put(element.getElementCode(), issue);
        }
        for (Map.Entry<String, AnalysisIssue> entry : issueByCode.entrySet()) {
            List<String> dependencies = new ArrayList<>();
            for (String code : dependencies(byCode.get(entry.getKey()))) {
                AnalysisIssue dependency = issueByCode.get(code);
                if (dependency != null) {
                    dependencies.add(dependency.getIssueId());
                }
            }
            entry.getValue().setDependsOnIssueIds(dependencies);
        }
        return new ArrayList<>(issueByCode.values());
    }

    private static boolean isMeaningful(AnalysisElement element) {
        SupportStatus status = element.getSupportStatus();
        return status != SupportStatus.SUPPORTED && status != SupportStatus.NOT_APPLICABLE
                || !element.getAdverseFactIds().isEmpty()
                || !element.getContestedFactIds().isEmpty();
    }

    private static List<String> dependencies(AnalysisElement element) {
        if (element == null) return List.of();
        return "TORT".equals(element.getDomain())
                ? TORT_DEPENDENCIES.getOrDefault(element.getElementCode(), List.of())
                : CONTRACT_DEPENDENCIES.getOrDefault(element.getElementCode(), List.of());
    }

    private static AnalysisIssue.Role role(String code) {
        return switch (code) {
            case "FORMATION", "VALIDITY", "CONTRACT_RELATION", "PROTECTED_INTEREST",
                    "TORT_ACT", "RESPONSIBLE_PARTY", "ATTRIBUTION_BASIS" -> AnalysisIssue.Role.FOUNDATIONAL;
            case "DEFENCE_EXEMPTION", "MITIGATION_EXEMPTION", "QUALITY_OBJECTION_WARRANTY",
                    "WARNING_PROTECTION" -> AnalysisIssue.Role.DEFENSIVE;
            case "LIMITATION_PROCEDURE", "TORT_LIMITATION" -> AnalysisIssue.Role.PROCEDURAL;
            case "LOSS", "LOSS_ITEMS", "LIABILITY_SCOPE", "COMPENSATION_SCOPE", "MEDICAL_EXPENSE",
                    "LOST_INCOME", "NURSING_NUTRITION", "DEPENDENT_DEATH_EXPENSE" ->
                    AnalysisIssue.Role.CALCULATION;
            default -> AnalysisIssue.Role.CORE;
        };
    }

    private static AnalysisIssue.DecisionImpact impact(Importance importance) {
        return importance == null
                ? AnalysisIssue.DecisionImpact.MEDIUM
                : AnalysisIssue.DecisionImpact.valueOf(importance.name());
    }

    private static List<String> factIds(AnalysisElement element) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.addAll(element.getSupportingFactIds());
        ids.addAll(element.getAdverseFactIds());
        ids.addAll(element.getContestedFactIds());
        return new ArrayList<>(ids);
    }

    private static String stableId(String sessionId, String revision, String elementId) {
        String seed = String.valueOf(sessionId) + "|" + revision + "|ISSUE|" + elementId;
        return "AI-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static String questionTitle(String name) {
        String base = name == null || name.isBlank() ? "该争点" : name.trim().replaceAll("[？?]+$", "");
        return base + "是否具备法律与事实依据？";
    }
}
