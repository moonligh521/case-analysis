package com.moonligh.caseanalysis.service.caseanalysis.research;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Creates and de-duplicates research questions shared by canonical issues. */
@Component
public class ResearchQuestionFactory {

    public List<ResearchQuestion> create(
            List<AnalysisIssue> issues, String sessionId, String revision) {
        Map<String, ResearchQuestion> byKey = new LinkedHashMap<>();
        for (AnalysisIssue issue : issues == null ? List.<AnalysisIssue>of() : issues) {
            if (issue == null
                    || issue.getStatus() == AnalysisIssue.Status.INACTIVE
                    || issue.getStatus() == AnalysisIssue.Status.STALE) {
                continue;
            }
            add(byKey, issue, ResearchQuestion.Type.PRIMARY, sessionId, revision);
            if (issue.getDecisionImpact() == AnalysisIssue.DecisionImpact.CRITICAL
                    || issue.getDecisionImpact() == AnalysisIssue.DecisionImpact.HIGH) {
                add(byKey, issue, ResearchQuestion.Type.COUNTER, sessionId, revision);
                if (issue.getRole() == AnalysisIssue.Role.DEFENSIVE) {
                    add(byKey, issue, ResearchQuestion.Type.EXCEPTION, sessionId, revision);
                }
                if (issue.getRole() == AnalysisIssue.Role.PROCEDURAL) {
                    add(byKey, issue, ResearchQuestion.Type.PROCEDURAL, sessionId, revision);
                }
            }
        }
        return new ArrayList<>(byKey.values());
    }

    private static void add(
            Map<String, ResearchQuestion> byKey,
            AnalysisIssue issue,
            ResearchQuestion.Type type,
            String sessionId,
            String revision) {
        List<String> elements = issue.getElementIds() == null
                ? List.of()
                : issue.getElementIds().stream().filter(java.util.Objects::nonNull).sorted().toList();
        List<String> semantics = issue.getElementCodes() == null || issue.getElementCodes().isEmpty()
                ? List.of(normalize(issue.getTitle()))
                : issue.getElementCodes().stream().filter(java.util.Objects::nonNull).sorted().toList();
        String key = type + "|" + normalize(issue.getDomain()) + "|" + normalize(issue.getScenarioCode())
                + "|" + normalize(issue.getTitle()) + "|" + String.join(",", semantics);
        ResearchQuestion existing = byKey.get(key);
        if (existing != null) {
            appendDistinct(existing.getIssueIds(), issue.getIssueId());
            mergeRefs(existing.getSourceRefs(), issue.getSourceRefs());
            ResearchQuestion.Priority incoming = priority(issue.getDecisionImpact());
            if (incoming.ordinal() < existing.getPriority().ordinal()) {
                existing.setPriority(incoming);
            }
            return;
        }
        ResearchQuestion question = new ResearchQuestion();
        question.setRqId(stableId(sessionId, revision, key));
        question.setQuery(query(issue.getTitle(), type));
        question.setDomain(issue.getDomain());
        question.setScenarioCode(issue.getScenarioCode());
        question.setIssueIds(new ArrayList<>(List.of(issue.getIssueId())));
        question.setElementIds(new ArrayList<>(elements));
        question.setElementCodes(new ArrayList<>(issue.getElementCodes() == null ? List.of() : issue.getElementCodes()));
        question.setType(type);
        question.setPriority(priority(issue.getDecisionImpact()));
        question.setExpectedAuthorityType(type == ResearchQuestion.Type.PROCEDURAL
                ? ResearchQuestion.ExpectedAuthorityType.NORMATIVE
                : ResearchQuestion.ExpectedAuthorityType.BOTH);
        question.setCoverageStatus(ResearchQuestion.CoverageStatus.PARTIAL);
        question.setSessionId(sessionId);
        question.setRevision(revision);
        question.setCreatedAt(Instant.now());
        question.setSourceRefs(new ArrayList<>(
                issue.getSourceRefs() == null ? List.of() : issue.getSourceRefs()));
        byKey.put(key, question);
    }

    private static ResearchQuestion.Priority priority(AnalysisIssue.DecisionImpact impact) {
        return impact == null
                ? ResearchQuestion.Priority.MEDIUM
                : ResearchQuestion.Priority.valueOf(impact.name());
    }

    private static void appendDistinct(List<String> values, String value) {
        if (value != null && !values.contains(value)) values.add(value);
    }

    private static void mergeRefs(List<SourceRef> target, List<SourceRef> incoming) {
        LinkedHashSet<String> ids = new LinkedHashSet<>(
                target.stream().map(SourceRef::refId).filter(java.util.Objects::nonNull).toList());
        for (SourceRef ref : incoming == null ? List.<SourceRef>of() : incoming) {
            if (ref != null && ids.add(ref.refId())) target.add(ref);
        }
    }

    private static String stableId(String sessionId, String revision, String key) {
        String seed = String.valueOf(sessionId) + "|" + revision + "|RQ|" + key;
        return "RQ-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static String query(String title, ResearchQuestion.Type type) {
        String base = title == null ? "争点" : title.replaceAll("[？?]+$", "");
        return switch (type) {
            case PRIMARY -> base + "的请求权基础、构成要件与适用规范";
            case COUNTER -> base + "的反向裁判规则、抗辩与不利解释";
            case EXCEPTION -> base + "的例外、免责与减责规则";
            case PROCEDURAL -> base + "的程序、时效与管辖规则";
        };
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[\\s：:？?，,。.、“”\"'（）()]", "");
    }
}
