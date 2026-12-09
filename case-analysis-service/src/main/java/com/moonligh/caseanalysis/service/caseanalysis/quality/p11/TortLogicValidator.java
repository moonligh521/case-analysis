package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class TortLogicValidator implements P11Validator {
    private static final Set<CanonicalElementCode> CODES = Set.of(
            CanonicalElementCode.PROTECTED_INTEREST, CanonicalElementCode.TORT_ACT,
            CanonicalElementCode.RESPONSIBLE_PARTY, CanonicalElementCode.ATTRIBUTION_BASIS,
            CanonicalElementCode.FAULT, CanonicalElementCode.DAMAGE, CanonicalElementCode.CAUSATION,
            CanonicalElementCode.LOSS_ITEMS, CanonicalElementCode.COMPENSATION_SCOPE,
            CanonicalElementCode.MEDICAL_CAUSATION);
    private static final Set<CanonicalElementCode> CORE = Set.of(
            CanonicalElementCode.PROTECTED_INTEREST, CanonicalElementCode.TORT_ACT,
            CanonicalElementCode.ATTRIBUTION_BASIS, CanonicalElementCode.CAUSATION);
    private static final Pattern RATIO =
            Pattern.compile("(责任比例|责任份额)[^。；]{0,12}\\d+(?:\\.\\d+)?\\s*[%％]");
    private static final Pattern TECHNICAL_CAUSATION =
            Pattern.compile("(医学|医疗|技术|鉴定)[^。；]{0,16}(因果|参与度).{0,12}(存在|为|认定|\\d+[%％])");
    private static final Pattern DAMAGE_AMOUNT =
            Pattern.compile("(赔偿|损害|损失)[^。；]{0,12}(金额|数额|合计|为)[^。；\\d]{0,8}(\\d[,.\\d]*)\\s*元");
    private static final Set<CaseFactSemanticType> SEMANTIC_TYPES =
            Set.of(CaseFactSemanticType.TEMPORAL_SEQUENCE, CaseFactSemanticType.CAUSAL_MECHANISM);

    public static Set<CanonicalElementCode> referencedElementCodes() {
        return CODES;
    }

    public static Set<CaseFactSemanticType> referencedSemanticTypes() {
        return SEMANTIC_TYPES;
    }

    @Override
    public String name() {
        return "tort-logic";
    }

    @Override
    public List<P11QualityIssue> validate(P11ValidationContext context) {
        if (!tort(context)) return List.of();
        List<P11QualityIssue> out = new ArrayList<>();
        damageAlone(context, out);
        temporalCausation(context, out);
        responsibleParty(context, out);
        modelDeterminations(context, out);
        missingCore(context, out);
        return out.stream().distinct().toList();
    }

    private static void damageAlone(P11ValidationContext context, List<P11QualityIssue> out) {
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (!supportive(conclusion)) continue;
            AnalysisIssue issue = P11ValidationSupport.issue(context, conclusion.getIssueId());
            AnalysisElement damage = scoped(context, issue, CanonicalElementCode.DAMAGE);
            AnalysisElement missing = firstUnsupported(context, issue, Set.of(
                    CanonicalElementCode.TORT_ACT, CanonicalElementCode.ATTRIBUTION_BASIS,
                    CanonicalElementCode.CAUSATION));
            if (damage != null && damage.getSupportStatus() == SupportStatus.SUPPORTED && missing != null) {
                out.add(blocker("TORT_DAMAGE_AS_LIABILITY",
                        List.of(conclusion.getIssueId(), damage.getElementId(), missing.getElementId()),
                        "损害事实不能替代侵害行为、归责基础或因果关系"));
            }
        }
    }

    private static void temporalCausation(P11ValidationContext context, List<P11QualityIssue> out) {
        for (AnalysisElement element : context.elements()) {
            if (!P11ValidationSupport.code(element, CanonicalElementCode.CAUSATION)
                    || !supported(element)) continue;
            List<CaseFact> facts = supportFacts(context, element);
            boolean verifiedMechanism = facts.stream().anyMatch(f ->
                    semantic(f, CaseFactSemanticType.CAUSAL_MECHANISM) && sourceBacked(f));
            boolean anyMechanism = facts.stream().anyMatch(f ->
                    semantic(f, CaseFactSemanticType.CAUSAL_MECHANISM));
            boolean temporalOnly = !facts.isEmpty() && facts.stream().allMatch(f ->
                    semantic(f, CaseFactSemanticType.TEMPORAL_SEQUENCE));
            List<String> related = new ArrayList<>();
            related.add(element.getElementId());
            facts.stream().map(CaseFact::getCaseFactId).forEach(related::add);
            if (temporalOnly) {
                out.add(blocker("TORT_TEMPORAL_SEQUENCE_AS_CAUSATION",
                        related,
                        "仅有时间先后不能证明因果关系"));
            } else if (anyMechanism && !verifiedMechanism) {
                out.add(blocker("TORT_CAUSATION_MECHANISM_UNVERIFIED",
                        related,
                        "因果机制仅有用户陈述或缺少材料来源，尚未核验"));
            }
        }
    }

    private static void responsibleParty(P11ValidationContext context, List<P11QualityIssue> out) {
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (!supportive(conclusion)) continue;
            AnalysisIssue issue = P11ValidationSupport.issue(context, conclusion.getIssueId());
            AnalysisElement party = scoped(context, issue, CanonicalElementCode.RESPONSIBLE_PARTY);
            if (party == null || party.getSupportStatus() != SupportStatus.SUPPORTED) continue;
            AnalysisElement attribution = scoped(context, issue, CanonicalElementCode.ATTRIBUTION_BASIS);
            AnalysisElement fault = scoped(context, issue, CanonicalElementCode.FAULT);
            if ((attribution == null || P11ValidationSupport.unsupported(attribution))
                    && (fault == null || P11ValidationSupport.unsupported(fault))) {
                out.add(blocker("TORT_RESPONSIBLE_PARTY_UNSUPPORTED",
                        List.of(conclusion.getIssueId(), party.getElementId()),
                        "责任主体缺少归责基础或过错依据"));
            }
        }
    }

    private static void modelDeterminations(P11ValidationContext context, List<P11QualityIssue> out) {
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            for (var row : block.statements()) {
                if (row == null || row.get("issueId") == null || !(row.get("canonicalIds") instanceof List<?>)) continue;
                String issueId = String.valueOf(row.get("issueId"));
                AnalysisIssue issue = P11ValidationSupport.issue(context, issueId);
                String text = StructuredTextWalker.assertionText(block.name(), row);
                PercentageAssertions assertions = percentageAssertions(block.name(), row);
                List<AnalysisElement> ratioElements = scopedElements(context, issue, Set.of(
                        CanonicalElementCode.RESPONSIBLE_PARTY,
                        CanonicalElementCode.ATTRIBUTION_BASIS,
                        CanonicalElementCode.FAULT));
                List<AnalysisElement> causalElements = scopedElements(context, issue, Set.of(
                        CanonicalElementCode.CAUSATION,
                        CanonicalElementCode.MEDICAL_CAUSATION));
                Set<BigDecimal> ratioSourceValues = canonicalPercentages(context, ratioElements);
                Set<BigDecimal> causalSourceValues = canonicalPercentages(context, causalElements);
                if (assertions.ratio()
                        && !ratioSourceValues.containsAll(assertions.ratioValues())) {
                    out.add(resultBlocker("TORT_MODEL_ASSIGNED_RATIO", issue, block.name(), issueId,
                            "无对应争点的已核验计算或鉴定来源时不得确定责任比例"));
                }
                if (assertions.technical()
                        && (!hasCanonicalMechanism(context, causalElements)
                        || !causalSourceValues.containsAll(assertions.technicalValues()))) {
                    out.add(resultBlocker("TORT_MODEL_DETERMINED_MEDICAL_CAUSATION", issue, block.name(), issueId,
                            "无对应争点的已核验鉴定来源时不得确定医学或技术因果"));
                }
                Set<BigDecimal> rowMoney = LegalNumericValues.fromAssertions(block.name(), row).money();
                if (DAMAGE_AMOUNT.matcher(text).find() && !canonicalMoney(
                        context, scopedElements(context, issue, Set.of(
                                CanonicalElementCode.DAMAGE, CanonicalElementCode.LOSS_ITEMS,
                                CanonicalElementCode.COMPENSATION_SCOPE))).containsAll(rowMoney)) {
                    out.add(resultBlocker("TORT_MODEL_DETERMINED_DAMAGES", issue, block.name(), issueId,
                            "无对应争点的已核验计算来源时不得确定损害数额"));
                }
            }
        }
    }

    private static void missingCore(P11ValidationContext context, List<P11QualityIssue> out) {
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (!supportive(conclusion)) continue;
            AnalysisIssue issue = P11ValidationSupport.issue(context, conclusion.getIssueId());
            for (String id : P11ValidationSupport.safe(issue == null ? null : issue.getElementIds())) {
                AnalysisElement element = P11ValidationSupport.element(context, id);
                if (element != null && contains(CORE, element)
                        && P11ValidationSupport.unsupported(element)) {
                    out.add(blocker("TORT_CERTAINTY_WITH_MISSING_ELEMENT",
                            List.of(conclusion.getIssueId(), id),
                            "侵权核心要件缺失时不得确定责任"));
                }
            }
        }
    }

    private static boolean hasCanonicalMechanism(
            P11ValidationContext context, List<AnalysisElement> elements) {
        return elements.stream()
                .filter(TortLogicValidator::supported)
                .flatMap(e -> supportFacts(context, e).stream())
                .anyMatch(f -> semantic(f, CaseFactSemanticType.CAUSAL_MECHANISM) && sourceBacked(f));
    }

    private static PercentageAssertions percentageAssertions(
            String projection, Map<String, Object> row) {
        Set<BigDecimal> ratios = new LinkedHashSet<>();
        Set<BigDecimal> technical = new LinkedHashSet<>();
        boolean ratioAssertion = false;
        boolean technicalAssertion = false;
        for (String text : StructuredTextWalker.assertionStrings(projection, row)) {
            String[] segments = text.split("[，,。；;\\n]");
            PercentageCategory[] direct = new PercentageCategory[segments.length];
            for (int i = 0; i < segments.length; i++) {
                if (TECHNICAL_CAUSATION.matcher(segments[i]).find()) {
                    direct[i] = PercentageCategory.TECHNICAL;
                    technicalAssertion = true;
                } else if (RATIO.matcher(segments[i]).find()) {
                    direct[i] = PercentageCategory.RATIO;
                    ratioAssertion = true;
                }
            }
            for (int i = 0; i < segments.length; i++) {
                Set<BigDecimal> values = LegalNumericValues.from(segments[i]).percentages();
                PercentageCategory category = direct[i] == null ? nearest(direct, i) : direct[i];
                if (category == PercentageCategory.TECHNICAL) {
                    technical.addAll(values);
                } else if (category == PercentageCategory.RATIO) {
                    ratios.addAll(values);
                }
            }
        }
        return new PercentageAssertions(
                ratioAssertion, technicalAssertion, Set.copyOf(ratios), Set.copyOf(technical));
    }

    private static PercentageCategory nearest(PercentageCategory[] categories, int index) {
        for (int distance = 1; distance < categories.length; distance++) {
            int left = index - distance;
            int right = index + distance;
            if (left >= 0 && categories[left] != null) return categories[left];
            if (right < categories.length && categories[right] != null) return categories[right];
        }
        return null;
    }

    private enum PercentageCategory {
        RATIO,
        TECHNICAL
    }

    private record PercentageAssertions(
            boolean ratio,
            boolean technical,
            Set<BigDecimal> ratioValues,
            Set<BigDecimal> technicalValues) {}

    private static Set<BigDecimal> canonicalPercentages(
            P11ValidationContext context, List<AnalysisElement> elements) {
        return canonicalValues(context, elements).stream()
                .flatMap(values -> values.percentages().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static Set<BigDecimal> canonicalMoney(
            P11ValidationContext context, List<AnalysisElement> elements) {
        return canonicalValues(context, elements).stream()
                .flatMap(values -> values.money().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static List<LegalNumericValues> canonicalValues(
            P11ValidationContext context, List<AnalysisElement> elements) {
        return elements.stream()
                .filter(TortLogicValidator::supported)
                .flatMap(e -> supportFacts(context, e).stream())
                .filter(TortLogicValidator::sourceBacked)
                .map(f -> LegalNumericValues.from(Map.of(
                        "statement", String.valueOf(f.getProposition()),
                        "payload", f.getPayload() == null ? Map.of() : f.getPayload())))
                .toList();
    }

    private static List<CaseFact> supportFacts(P11ValidationContext context, AnalysisElement element) {
        if (element == null) return List.of();
        Set<String> factIds = new LinkedHashSet<>(P11ValidationSupport.safe(element.getSupportingFactIds()));
        for (String propositionId : P11ValidationSupport.safe(element.getPropositionIds())) {
            context.propositions().stream()
                    .filter(p -> p != null && propositionId.equals(p.getPropositionId()))
                    .findFirst().ifPresent(p -> factIds.addAll(P11ValidationSupport.safe(p.getSupportingFactIds())));
        }
        Set<String> evidenceIds = new LinkedHashSet<>(P11ValidationSupport.safe(element.getEvidenceIds()));
        return context.canonicalFacts().stream()
                .filter(java.util.Objects::nonNull)
                .filter(f -> factIds.contains(f.getCaseFactId())
                        || P11ValidationSupport.safe(f.getEvidenceIds()).stream().anyMatch(evidenceIds::contains))
                .toList();
    }

    private static boolean sourceBacked(CaseFact fact) {
        return fact != null && P11ValidationSupport.safe(fact.getSourceRefs()).stream()
                .anyMatch(ref -> ref != null && (ref.type() == SourceRefType.MATERIAL_SEGMENT
                        || ref.type() == SourceRefType.LAWYER_CONFIRMATION));
    }

    private static boolean semantic(CaseFact fact, CaseFactSemanticType type) {
        return fact != null && type.code().equalsIgnoreCase(fact.getSemanticType());
    }

    private static boolean supported(AnalysisElement element) {
        return element != null && (element.getSupportStatus() == SupportStatus.SUPPORTED
                || element.getSupportStatus() == SupportStatus.PARTIALLY_SUPPORTED);
    }

    private static AnalysisElement scoped(
            P11ValidationContext context, AnalysisIssue issue, CanonicalElementCode code) {
        if (issue == null) return null;
        return P11ValidationSupport.safe(issue.getElementIds()).stream()
                .map(id -> P11ValidationSupport.element(context, id))
                .filter(e -> P11ValidationSupport.code(e, code)).findFirst().orElse(null);
    }

    private static AnalysisElement firstUnsupported(
            P11ValidationContext context, AnalysisIssue issue, Set<CanonicalElementCode> codes) {
        if (issue == null) return null;
        return P11ValidationSupport.safe(issue.getElementIds()).stream()
                .map(id -> P11ValidationSupport.element(context, id))
                .filter(e -> e != null && contains(codes, e) && P11ValidationSupport.unsupported(e))
                .findFirst().orElse(null);
    }

    private static List<AnalysisElement> scopedElements(
            P11ValidationContext context, AnalysisIssue issue, Set<CanonicalElementCode> codes) {
        if (issue == null) return List.of();
        return P11ValidationSupport.safe(issue.getElementIds()).stream()
                .map(id -> P11ValidationSupport.element(context, id))
                .filter(e -> e != null && contains(codes, e)).toList();
    }

    private static boolean contains(Set<CanonicalElementCode> codes, AnalysisElement element) {
        return codes.stream().anyMatch(code -> P11ValidationSupport.code(element, code));
    }

    private static P11QualityIssue resultBlocker(
            String code, AnalysisIssue issue, String block, String issueId, String message) {
        String repair = issue == null ? "STEP3/P05" : P11ValidationSupport.FACT_REPAIR;
        return P11ValidationSupport.blocker(code, List.of(block, issueId), message, repair);
    }

    private static boolean tort(P11ValidationContext context) {
        return context.elements().stream().anyMatch(e -> e != null && "TORT".equalsIgnoreCase(e.getDomain()))
                || (context.session() != null && context.session().getOrganize() != null
                        && "TORT".equalsIgnoreCase(context.session().getOrganize().getScenarioType()));
    }

    private static boolean supportive(IssueConclusion conclusion) {
        return conclusion != null
                && conclusion.getConclusionType() == IssueConclusion.ConclusionType.SUPPORTIVE;
    }

    private static P11QualityIssue blocker(String code, List<String> ids, String message) {
        return P11ValidationSupport.blocker(code, ids, message, P11ValidationSupport.FACT_REPAIR);
    }
}
