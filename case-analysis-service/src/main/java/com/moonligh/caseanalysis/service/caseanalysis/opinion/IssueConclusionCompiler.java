package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Deterministically compiles P05's authoritative structured conclusion. */
@Component
public class IssueConclusionCompiler {
    public record NarrativeDraft(
            IssueConclusion.ConclusionType conclusionType,
            String conclusion,
            List<String> authorityRefIds,
            Map<String, String> partyArguments,
            List<String> conditions,
            List<String> nextActions) {
        public NarrativeDraft {
            authorityRefIds = authorityRefIds == null ? List.of() : List.copyOf(authorityRefIds);
            partyArguments = partyArguments == null ? Map.of() : Map.copyOf(partyArguments);
            conditions = conditions == null ? List.of() : List.copyOf(conditions);
            nextActions = nextActions == null ? List.of() : List.copyOf(nextActions);
        }

        public NarrativeDraft(
                IssueConclusion.ConclusionType conclusionType,
                String conclusion,
                List<String> authorityRefIds) {
            this(conclusionType, conclusion, authorityRefIds, Map.of(), List.of(), List.of());
        }
    }

    public IssueConclusion compile(
            AnalysisIssue issue,
            List<AnalysisElement> elements,
            List<ResearchQuestion> questions,
            List<AuthorityRef> authorities,
            NarrativeDraft narrative,
            String sessionId,
            String revision) {
        return compile(issue, elements, questions, authorities, narrative, sessionId, revision, Map.of());
    }

    public IssueConclusion compile(
            AnalysisIssue issue,
            List<AnalysisElement> elements,
            List<ResearchQuestion> questions,
            List<AuthorityRef> authorities,
            NarrativeDraft narrative,
            String sessionId,
            String revision,
            Map<String, IssueConclusion.ConclusionType> dependencyTypes) {
        if (issue == null || !StringUtils.hasText(issue.getIssueId())) {
            throw new IllegalArgumentException("IssueConclusion requires a canonical issueId");
        }
        Set<String> allowedElements = new LinkedHashSet<>(
                issue.getElementIds() == null ? List.of() : issue.getElementIds());
        List<AnalysisElement> scoped = (elements == null ? List.<AnalysisElement>of() : elements).stream()
                .filter(java.util.Objects::nonNull)
                .filter(e -> allowedElements.contains(e.getElementId()))
                .toList();
        List<ResearchQuestion> scopedQuestions =
                (questions == null ? List.<ResearchQuestion>of() : questions).stream()
                        .filter(java.util.Objects::nonNull)
                        .filter(q -> q.getIssueIds() != null && q.getIssueIds().contains(issue.getIssueId()))
                        .toList();
        Set<String> scopedRqIds = scopedQuestions.stream()
                .map(ResearchQuestion::getRqId)
                .filter(StringUtils::hasText)
                .collect(java.util.stream.Collectors.toSet());
        List<AuthorityRef> verified = (authorities == null ? List.<AuthorityRef>of() : authorities).stream()
                .filter(java.util.Objects::nonNull)
                .filter(a -> a.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED)
                .filter(a -> StringUtils.hasText(a.getRetrievalHitId()))
                .filter(a -> a.getIssueIds() != null
                        && !a.getIssueIds().isEmpty()
                        && a.getIssueIds().contains(issue.getIssueId()))
                .filter(a -> StringUtils.hasText(a.getRqId()) && scopedRqIds.contains(a.getRqId()))
                .toList();

        IssueConclusion result = new IssueConclusion();
        result.setConclusionId("IC-" + java.util.UUID.nameUUIDFromBytes(
                (sessionId + "|" + revision + "|" + issue.getIssueId()).getBytes(StandardCharsets.UTF_8)));
        result.setIssueId(issue.getIssueId());
        for (AnalysisElement element : scoped) {
            classify(result, element);
            if (element.getSupportStatus() == SupportStatus.SUPPORTED
                    || element.getSupportStatus() == SupportStatus.PARTIALLY_SUPPORTED) {
                result.getEstablishedFactIds().addAll(element.getSupportingFactIds());
            }
            if (element.getSupportStatus() != SupportStatus.SUPPORTED) {
                result.getUnprovenElementIds().add(element.getElementId());
                result.getEvidenceGapIds().add(element.getElementId());
                if (element.getMissingFactQuestions() != null) {
                    result.getNextActions().addAll(element.getMissingFactQuestions());
                }
            }
        }
        distinct(result.getEstablishedFactIds());
        Set<String> counterRqIds = scopedQuestions.stream()
                .filter(q -> q.getType() == ResearchQuestion.Type.COUNTER)
                .map(ResearchQuestion::getRqId).collect(java.util.stream.Collectors.toSet());
        result.setCounterAuthorityRefs(verified.stream()
                .filter(a -> counterRqIds.contains(a.getRqId()))
                .map(AuthorityRef::getRetrievalHitId).distinct().toList());
        result.setAuthorityRefs(verified.stream()
                .filter(a -> !counterRqIds.contains(a.getRqId()))
                .map(AuthorityRef::getRetrievalHitId).distinct().toList());

        IssueConclusion.ConclusionType type = baseType(result);
        boolean hasVerifiedNormative = verified.stream()
                .anyMatch(a -> a.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE);
        if (scopedQuestions.isEmpty()) {
            type = IssueConclusion.ConclusionType.UNDETERMINED;
            result.getConditions().add("尚未形成可审计的研究问题。");
        } else if (!hasVerifiedNormative) {
            type = IssueConclusion.ConclusionType.CONDITIONAL;
            result.getConditions().add("尚无 VERIFIED 规范法源，不得形成确定支持或不利结论。");
        }
        boolean criticalGap = scopedQuestions.stream().anyMatch(IssueConclusionCompiler::isCriticalGap);
        if (criticalGap) {
            type = result.getSupportingElementIds().isEmpty() && result.getAdverseElementIds().isEmpty()
                    ? IssueConclusion.ConclusionType.UNDETERMINED
                    : IssueConclusion.ConclusionType.CONDITIONAL;
            result.getConditions().add("关键法源研究尚未闭环，完成 VERIFIED 规范依据核验后方可形成终局结论。");
        }
        scopedQuestions.stream()
                .flatMap(question -> (question.getCoverageNotes() == null
                        ? List.<String>of() : question.getCoverageNotes()).stream())
                .filter(StringUtils::hasText)
                .distinct()
                .forEach(result.getConditions()::add);
        boolean uncertainDependency = issue.getDependsOnIssueIds().stream()
                .map(id -> dependencyTypes == null ? null : dependencyTypes.get(id))
                .anyMatch(dependency -> dependency == IssueConclusion.ConclusionType.CONDITIONAL
                        || dependency == IssueConclusion.ConclusionType.UNDETERMINED);
        if (uncertainDependency && (type == IssueConclusion.ConclusionType.SUPPORTIVE
                || type == IssueConclusion.ConclusionType.ADVERSE)) {
            type = IssueConclusion.ConclusionType.CONDITIONAL;
            result.getConditions().add("前置争点尚为附条件或未确定结论，本争点同步降级。");
        }
        if (!result.getUnknownElementIds().isEmpty()) {
            result.getConditions().add("未证明要件完成补证并回写 canonical ledger。");
        }
        List<String> allowedAuthorityIds = verifiedIds(verified);
        NarrativeDraft sanitizedNarrative = sanitizeNarrative(narrative, allowedAuthorityIds);
        if (narrative != null) {
            result.getPartyArguments().putAll(narrative.partyArguments());
            result.getConditions().addAll(narrative.conditions());
            result.getNextActions().addAll(narrative.nextActions());
            List<String> rejected = narrative.authorityRefIds().stream()
                    .filter(id -> !allowedAuthorityIds.contains(id)).distinct().toList();
            if (!rejected.isEmpty()) {
                result.getConditions().add("已剔除非本争点 VERIFIED authority IDs：" + String.join(",", rejected));
            }
        }
        if (result.getPartyArguments().isEmpty()) {
            result.getPartyArguments().put("CLAIMANT",
                    result.getSupportingElementIds().isEmpty() ? "现有材料尚不足以支持主张。" : "主张方援引已支持要件。");
            result.getPartyArguments().put("RESPONDENT",
                    result.getAdverseElementIds().isEmpty() ? "相对方可就未知要件提出抗辩。" : "相对方援引不利或争议要件。");
        }
        if (allowedElements.isEmpty()) {
            type = IssueConclusion.ConclusionType.UNDETERMINED;
            result.getConditions().add("该人工争点尚未挂接 canonical 事实或要件，需补充关联后重算。");
        }
        result.setConclusionType(type);
        result.setConclusion(acceptedNarrative(sanitizedNarrative, type, allowedAuthorityIds)
                ? sanitizedNarrative.conclusion().trim()
                : defaultConclusion(type));
        result.setSessionId(sessionId);
        result.setRevision(revision);
        result.setCreatedAt(Instant.now());
        result.setSourceRefs(collectSourceRefs(issue, scoped, scopedQuestions, verified));
        return result;
    }

    private static void classify(IssueConclusion result, AnalysisElement element) {
        switch (element.getSupportStatus()) {
            case SUPPORTED -> result.getSupportingElementIds().add(element.getElementId());
            case UNSUPPORTED -> result.getAdverseElementIds().add(element.getElementId());
            case CONTESTED -> {
                result.getAdverseElementIds().add(element.getElementId());
                result.getUnknownElementIds().add(element.getElementId());
            }
            case PARTIALLY_SUPPORTED, UNKNOWN ->
                    result.getUnknownElementIds().add(element.getElementId());
            case NOT_APPLICABLE -> { }
        }
    }

    private static IssueConclusion.ConclusionType baseType(IssueConclusion result) {
        boolean supporting = !result.getSupportingElementIds().isEmpty();
        boolean adverse = !result.getAdverseElementIds().isEmpty();
        boolean unknown = !result.getUnknownElementIds().isEmpty();
        if (!supporting && !adverse) return IssueConclusion.ConclusionType.UNDETERMINED;
        if (adverse && !supporting && !unknown) return IssueConclusion.ConclusionType.ADVERSE;
        if (supporting && !adverse && !unknown) return IssueConclusion.ConclusionType.SUPPORTIVE;
        return IssueConclusion.ConclusionType.CONDITIONAL;
    }

    private static boolean isCriticalGap(ResearchQuestion question) {
        boolean important = question.getPriority() == ResearchQuestion.Priority.CRITICAL
                || question.getPriority() == ResearchQuestion.Priority.HIGH;
        return important && (question.getCoverageStatus() == ResearchQuestion.CoverageStatus.CRITICAL_GAP
                || question.getCoverageStatus() == ResearchQuestion.CoverageStatus.NO_AUTHORITY);
    }

    private static boolean acceptedNarrative(
            NarrativeDraft narrative,
            IssueConclusion.ConclusionType type,
            List<String> allowedAuthorities) {
        return narrative != null
                && narrative.conclusionType() == type
                && StringUtils.hasText(narrative.conclusion())
                && allowedAuthorities.containsAll(narrative.authorityRefIds());
    }

    private static List<String> verifiedIds(List<AuthorityRef> verified) {
        return verified.stream().map(AuthorityRef::getRetrievalHitId).distinct().toList();
    }

    private static NarrativeDraft sanitizeNarrative(
            NarrativeDraft narrative, List<String> allowedAuthorities) {
        if (narrative == null) return null;
        return new NarrativeDraft(
                narrative.conclusionType(),
                narrative.conclusion(),
                narrative.authorityRefIds().stream().filter(allowedAuthorities::contains).distinct().toList(),
                narrative.partyArguments(),
                narrative.conditions(),
                narrative.nextActions());
    }

    private static String defaultConclusion(IssueConclusion.ConclusionType type) {
        return switch (type) {
            case SUPPORTIVE -> "现有 canonical ledger 与 VERIFIED 法源支持该争点。";
            case ADVERSE -> "现有 canonical ledger 对该争点形成不利结论。";
            case CONDITIONAL -> "现有材料仅支持附条件结论，须完成所列研究或补证动作。";
            case UNDETERMINED -> "关键要件或法源尚未闭环，当前无法形成确定结论。";
        };
    }

    private static List<SourceRef> collectSourceRefs(
            AnalysisIssue issue,
            List<AnalysisElement> elements,
            List<ResearchQuestion> questions,
            List<AuthorityRef> authorities) {
        List<SourceRef> out = new ArrayList<>();
        addRefs(out, issue.getSourceRefs());
        elements.forEach(e -> addRefs(out, e.getSourceRefs()));
        questions.forEach(q -> addRefs(out, q.getSourceRefs()));
        authorities.forEach(a -> addRefs(out, a.getSourceRefs()));
        return out;
    }

    private static void addRefs(List<SourceRef> target, List<SourceRef> refs) {
        Set<String> existing = target.stream()
                .map(SourceRef::refId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        for (SourceRef ref : refs == null ? List.<SourceRef>of() : refs) {
            if (ref != null && StringUtils.hasText(ref.refId()) && existing.add(ref.refId())) target.add(ref);
        }
    }

    private static void distinct(List<String> values) {
        List<String> copy = new ArrayList<>(new LinkedHashSet<>(values));
        values.clear();
        values.addAll(copy);
    }
}
