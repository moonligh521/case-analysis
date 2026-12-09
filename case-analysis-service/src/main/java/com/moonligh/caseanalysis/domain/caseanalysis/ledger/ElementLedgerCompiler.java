package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Applies deterministic rule-pack mappings before any optional semantic association. */
@Component
public class ElementLedgerCompiler {
    private final Clock clock;
    private final DeterministicSemanticMatcher semanticMatcher;

    public ElementLedgerCompiler() {
        this(Clock.systemUTC(), new DeterministicSemanticMatcher());
    }

    public ElementLedgerCompiler(Clock clock) {
        this(clock, new DeterministicSemanticMatcher());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ElementLedgerCompiler(Clock clock, DeterministicSemanticMatcher semanticMatcher) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.semanticMatcher = java.util.Objects.requireNonNull(semanticMatcher, "semanticMatcher");
    }

    public List<AnalysisElement> compile(
            List<CaseFact> facts,
            List<AnalysisProposition> propositions,
            List<DomainRulePack> packs) {
        return compile("", "", facts, propositions, packs);
    }

    public List<AnalysisElement> compile(
            String sessionId,
            String revision,
            List<CaseFact> facts,
            List<AnalysisProposition> propositions,
            List<DomainRulePack> packs) {
        return compile(sessionId, revision, facts, propositions, packs, Instant.now(clock));
    }

    public List<AnalysisElement> compile(
            String sessionId,
            String revision,
            List<CaseFact> facts,
            List<AnalysisProposition> propositions,
            List<DomainRulePack> packs,
            Instant compiledAt) {
        List<CaseFact> safeFacts = facts == null ? List.of() : facts;
        Map<String, AnalysisProposition> propositionByFact = (propositions == null
                        ? List.<AnalysisProposition>of()
                        : propositions)
                .stream()
                .filter(java.util.Objects::nonNull)
                .filter(p -> p.getSupportingFactIds() != null)
                .flatMap(p -> p.getSupportingFactIds().stream().map(factId -> Map.entry(factId, p)))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
        List<AnalysisElement> out = new ArrayList<>();
        Instant timestamp = compiledAt == null ? Instant.now(clock) : compiledAt;
        for (DomainRulePack pack : packs == null ? List.<DomainRulePack>of() : packs) {
            for (ElementRule rule : pack.elements()) {
                out.add(compileRule(sessionId, revision, safeFacts, propositionByFact, pack, rule, timestamp));
            }
        }
        return List.copyOf(out);
    }

    private AnalysisElement compileRule(
            String sessionId,
            String revision,
            List<CaseFact> facts,
            Map<String, AnalysisProposition> propositionByFact,
            DomainRulePack pack,
            ElementRule rule,
            Instant compiledAt) {
        List<CaseFact> affirmative = new ArrayList<>();
        List<CaseFact> adverse = new ArrayList<>();
        List<CaseFact> contested = new ArrayList<>();
        List<CaseFact> matched = new ArrayList<>();
        for (CaseFact fact : facts) {
            DeterministicSemanticMatcher.Relation relation = relation(fact, rule);
            if (relation == DeterministicSemanticMatcher.Relation.NONE) continue;
            matched.add(fact);
            if (isContested(fact)) {
                contested.add(fact);
            } else if (relation == DeterministicSemanticMatcher.Relation.ADVERSE
                    || "REJECTED".equals(upper(fact.getStatus()))) {
                adverse.add(fact);
            } else if (isAffirmativeState(fact)) {
                affirmative.add(fact);
            }
        }

        AnalysisElement row = new AnalysisElement();
        row.setElementId(LedgerIds.element(sessionId, revision, pack.code(), rule.elementCode()));
        row.setDomain(rule.domain());
        row.setScenarioCode(rule.scenarioCode());
        row.setElementCode(rule.elementCode());
        row.setName(rule.name());
        row.setImportance(importance(rule.importance()));
        row.setSupportingFactIds(ids(affirmative));
        row.setAdverseFactIds(ids(adverse));
        row.setContestedFactIds(ids(contested));
        row.setPropositionIds(matched.stream()
                .map(CaseFact::getCaseFactId)
                .map(propositionByFact::get)
                .filter(java.util.Objects::nonNull)
                .map(AnalysisProposition::getPropositionId)
                .distinct()
                .toList());
        row.setEvidenceIds(matched.stream()
                .filter(java.util.Objects::nonNull)
                .map(CaseFact::getEvidenceIds)
                .filter(java.util.Objects::nonNull)
                .flatMap(List::stream)
                .distinct()
                .toList());
        SupportStatus status = status(affirmative, adverse, contested);
        row.setSupportStatus(status);
        row.setInformationState(informationState(status, affirmative));
        if (status != SupportStatus.SUPPORTED && StringUtils.hasText(rule.missingQuestion())) {
            row.setMissingFactQuestions(List.of(rule.missingQuestion()));
        }
        row.setBurdenParty(BurdenParty.UNSURE);
        row.setBurdenType(BurdenType.ASSERTION);
        row.setCurrentProofStrength(switch (status) {
            case SUPPORTED -> ProofStrength.STRONG;
            case PARTIALLY_SUPPORTED -> ProofStrength.MEDIUM;
            case CONTESTED -> ProofStrength.CONTESTED;
            default -> ProofStrength.NONE;
        });
        row.setSessionId(sessionId);
        row.setRevision(revision);
        row.setCreatedAt(compiledAt);
        List<SourceRef> refs = new ArrayList<>();
        refs.add(new SourceRef(
                null, null, null, null, null, rule.name(), null,
                SourceRefType.RULE, pack.code() + ":" + pack.version() + ":" + rule.elementCode()));
        matched.stream()
                .map(CaseFact::getSourceRefs)
                .filter(java.util.Objects::nonNull)
                .flatMap(List::stream)
                .forEach(refs::add);
        row.setSourceRefs(refs.stream().distinct().toList());
        return row;
    }

    private DeterministicSemanticMatcher.Relation relation(CaseFact fact, ElementRule rule) {
        if (fact == null) {
            return DeterministicSemanticMatcher.Relation.NONE;
        }
        String type = upper(fact.getSemanticType());
        DeterministicSemanticMatcher.Relation keyword =
                semanticMatcher.match(fact.getProposition(), rule.supportKeywords(), rule.matchMode());
        if (keyword != DeterministicSemanticMatcher.Relation.NONE) return keyword;
        if (semanticMatcher.mentions(fact.getProposition(), rule.supportKeywords())) {
            return DeterministicSemanticMatcher.Relation.NONE;
        }
        boolean specificSemantic = !"CONTRACT".equals(type)
                && !"TORT".equals(type)
                && !"CASE_FACT".equals(type)
                && !"OTHER".equals(type);
        boolean semantic = specificSemantic
                && rule.semanticTypes().stream().map(ElementLedgerCompiler::upper).anyMatch(type::equals);
        if (CaseFactSemanticType.CAUSAL_MECHANISM.code().equals(type)) {
            semantic = rule.semanticTypes().stream().map(ElementLedgerCompiler::upper)
                    .anyMatch(value -> CaseFactSemanticType.CAUSATION.code().equals(value)
                            || CaseFactSemanticType.MEDICAL_CAUSATION.code().equals(value));
        } else if (CaseFactSemanticType.TEMPORAL_SEQUENCE.code().equals(type)) {
            semantic = rule.semanticTypes().stream().map(ElementLedgerCompiler::upper)
                    .anyMatch(CaseFactSemanticType.CAUSATION.code()::equals);
        }
        return semantic
                ? DeterministicSemanticMatcher.Relation.SUPPORT
                : DeterministicSemanticMatcher.Relation.NONE;
    }

    private static SupportStatus status(
            List<CaseFact> affirmative, List<CaseFact> adverse, List<CaseFact> contested) {
        if (!adverse.isEmpty() || !contested.isEmpty()) {
            return SupportStatus.CONTESTED;
        }
        boolean strong = affirmative.stream().anyMatch(ElementLedgerCompiler::isStrong);
        if (strong) {
            return SupportStatus.SUPPORTED;
        }
        if (!affirmative.isEmpty()) {
            return SupportStatus.PARTIALLY_SUPPORTED;
        }
        return SupportStatus.UNSUPPORTED;
    }

    private static boolean isAffirmativeState(CaseFact fact) {
        InformationState state = fact.getInformationState();
        return state == null
                || state == InformationState.MATERIAL_PROVEN
                || state == InformationState.LAWYER_CONFIRMED
                || state == InformationState.USER_STATED;
    }

    private static InformationState informationState(SupportStatus status, List<CaseFact> affirmative) {
        if (status == SupportStatus.CONTESTED) return InformationState.CONTESTED;
        if (status == SupportStatus.UNSUPPORTED || status == SupportStatus.UNKNOWN) return InformationState.MISSING;
        if (affirmative.stream().anyMatch(f -> f.getInformationState() == InformationState.LAWYER_CONFIRMED)) {
            return InformationState.LAWYER_CONFIRMED;
        }
        if (affirmative.stream().anyMatch(f -> f.getInformationState() == InformationState.MATERIAL_PROVEN)) {
            return InformationState.MATERIAL_PROVEN;
        }
        if (affirmative.stream().anyMatch(f -> f.getInformationState() == InformationState.USER_STATED)) {
            return InformationState.USER_STATED;
        }
        return InformationState.INFERRED;
    }

    private static boolean isStrong(CaseFact fact) {
        if (fact.getInformationState() != null) {
            return fact.getInformationState() == InformationState.MATERIAL_PROVEN
                    || fact.getInformationState() == InformationState.LAWYER_CONFIRMED;
        }
        String status = upper(fact.getStatus());
        return "PROVEN".equals(status) || "VERIFIED".equals(status) || "LAWYER_CONFIRMED".equals(status);
    }

    private static boolean isContested(CaseFact fact) {
        if (fact.getInformationState() == InformationState.CONTESTED) return true;
        String status = upper(fact.getStatus());
        return "CONFLICTING".equals(status) || "CONTESTED".equals(status);
    }

    private static Importance importance(String value) {
        if ("CORE".equalsIgnoreCase(value)) return Importance.CRITICAL;
        if ("ENHANCEMENT".equalsIgnoreCase(value)) return Importance.HIGH;
        try {
            return Importance.valueOf(upper(value));
        } catch (Exception ignored) {
            return Importance.MEDIUM;
        }
    }

    private static List<String> ids(List<CaseFact> facts) {
        return facts.stream().map(CaseFact::getCaseFactId).filter(StringUtils::hasText).distinct().toList();
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
