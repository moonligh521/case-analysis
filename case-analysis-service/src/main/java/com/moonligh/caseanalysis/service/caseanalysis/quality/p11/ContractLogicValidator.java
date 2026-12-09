package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentConclusionGate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ContractLogicValidator implements P11Validator {
    private static final Set<CanonicalElementCode> CODES = Set.of(
            CanonicalElementCode.PRIMARY_OBLIGATION, CanonicalElementCode.PERFORMANCE,
            CanonicalElementCode.OBLIGATION_TRIGGER, CanonicalElementCode.INSPECTION_ACCEPTANCE,
            CanonicalElementCode.SERVICE_ACCEPTANCE, CanonicalElementCode.BREACH,
            CanonicalElementCode.LOSS, CanonicalElementCode.CONTRACT_CAUSATION,
            CanonicalElementCode.LIABILITY_SCOPE);
    private static final Set<CanonicalElementCode> CERTAINTY_SENSITIVE = Set.of(
            CanonicalElementCode.OBLIGATION_TRIGGER, CanonicalElementCode.BREACH,
            CanonicalElementCode.LOSS, CanonicalElementCode.CONTRACT_CAUSATION,
            CanonicalElementCode.LIABILITY_SCOPE);
    private static final Pattern CALCULATION = Pattern.compile(
            "([0-9]+(?:\\.[0-9]+)?)\\s*-\\s*([0-9]+(?:\\.[0-9]+)?)\\s*=\\s*([0-9]+(?:\\.[0-9]+)?)");

    public static Set<CanonicalElementCode> referencedElementCodes() {
        return CODES;
    }

    @Override
    public String name() {
        return "contract-logic";
    }

    @Override
    public List<P11QualityIssue> validate(P11ValidationContext context) {
        if (!contract(context)) return List.of();
        List<P11QualityIssue> out = new ArrayList<>();
        validateClaims(context, out);
        validatePaymentDue(context, out);
        validateReceiptAndAcceptance(context, out);
        validateUnsupportedCertainty(context, out);
        validateConditionalProjection(context, out);
        return out.stream().distinct().toList();
    }

    private static void validateClaims(P11ValidationContext context, List<P11QualityIssue> out) {
        if (context.session() == null) return;
        for (ClaimItem claim : P11ValidationSupport.safe(context.session().getClaimLedger())) {
            if (claim == null || claim.getCalculation() == null || claim.getProvenDueAmount() == null) continue;
            Matcher matcher = CALCULATION.matcher(claim.getCalculation().replace(",", ""));
            if (!matcher.find()) continue;
            BigDecimal calculated = new BigDecimal(matcher.group(1)).subtract(new BigDecimal(matcher.group(2)));
            BigDecimal written = new BigDecimal(matcher.group(3));
            if (calculated.compareTo(written) != 0 || written.compareTo(claim.getProvenDueAmount()) != 0) {
                out.add(blocker("CONTRACT_DEBT_ARITHMETIC_MISMATCH", List.of(claim.getClaimId()),
                        "本金计算、已付金额与已证明欠款不一致", P11ValidationSupport.FACT_REPAIR));
            }
        }
    }

    private static void validatePaymentDue(P11ValidationContext context, List<P11QualityIssue> out) {
        PaymentConclusionGate gate = new PaymentConclusionGate();
        var organize = context.session() == null ? null : context.session().getOrganize();
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            for (var row : block.statements()) {
                if (row == null || row.get("issueId") == null) continue;
                String issueId = String.valueOf(row.get("issueId"));
                String text = rowText(block.name(), row);
                if (!PaymentConclusionGate.stripNegations(text).matches(
                        "(?s).*(付款条件已成就|已到期|应当支付|应支付).*")) continue;
                AnalysisIssue issue = P11ValidationSupport.issue(context, issueId);
                for (String id : P11ValidationSupport.safe(issue == null ? null : issue.getElementIds())) {
                    AnalysisElement element = P11ValidationSupport.element(context, id);
                    if ((P11ValidationSupport.code(element, CanonicalElementCode.OBLIGATION_TRIGGER)
                                    || P11ValidationSupport.code(element, CanonicalElementCode.INSPECTION_ACCEPTANCE)
                                    || P11ValidationSupport.code(element, CanonicalElementCode.SERVICE_ACCEPTANCE))
                            && P11ValidationSupport.unsupported(element)) {
                        out.add(blocker("CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION",
                                List.of(element.getElementId()),
                                "对应付款触发或验收要件未证明时不得确定到期",
                                P11ValidationSupport.FACT_REPAIR));
                    }
                }
                for (var finding : gate.validate(block.name(), text, organize)) {
                    out.add(blocker("CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION",
                            List.of(issueId, finding.phase()), finding.message(),
                            P11ValidationSupport.FACT_REPAIR));
                }
            }
        }
    }

    private static void validateReceiptAndAcceptance(P11ValidationContext context, List<P11QualityIssue> out) {
        for (AnalysisElement element : context.elements()) {
            if (element == null || element.getSupportStatus() != SupportStatus.SUPPORTED) continue;
            List<String> facts = P11ValidationSupport.safe(element.getSupportingFactIds());
            if (facts.size() != 1) continue;
            CaseFact fact = canonicalFact(context, facts.get(0));
            if (fact == null) continue;
            String text = String.valueOf(fact.getProposition());
            if ((P11ValidationSupport.code(element, CanonicalElementCode.INSPECTION_ACCEPTANCE)
                            || P11ValidationSupport.code(element, CanonicalElementCode.SERVICE_ACCEPTANCE))
                    && (CaseFactSemanticType.DELIVERY.code().equalsIgnoreCase(fact.getSemanticType())
                            || text.contains("签收"))
                    && !text.contains("验收")) {
                out.add(blocker("CONTRACT_RECEIPT_AS_ACCEPTANCE",
                        List.of(element.getElementId(), fact.getCaseFactId()),
                        "签收不能单独证明检验验收合格", P11ValidationSupport.FACT_REPAIR));
            }
            if (P11ValidationSupport.code(element, CanonicalElementCode.OBLIGATION_TRIGGER)
                    && CaseFactSemanticType.ACCEPTANCE.code().equalsIgnoreCase(fact.getSemanticType())) {
                out.add(blocker("CONTRACT_ACCEPTANCE_AS_PAYMENT_DUE",
                        List.of(element.getElementId(), fact.getCaseFactId()),
                        "验收不能单独证明付款期限届满", P11ValidationSupport.FACT_REPAIR));
            }
        }
    }

    private static void validateUnsupportedCertainty(P11ValidationContext context, List<P11QualityIssue> out) {
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (conclusion == null
                    || conclusion.getConclusionType() != IssueConclusion.ConclusionType.SUPPORTIVE) continue;
            AnalysisIssue issue = P11ValidationSupport.issue(context, conclusion.getIssueId());
            for (String elementId : P11ValidationSupport.safe(issue == null ? null : issue.getElementIds())) {
                AnalysisElement element = P11ValidationSupport.element(context, elementId);
                if (element != null && contains(CERTAINTY_SENSITIVE, element)
                        && P11ValidationSupport.unsupported(element)) {
                    out.add(blocker("CONTRACT_CERTAINTY_WITH_UNSUPPORTED_ELEMENT",
                            List.of(conclusion.getIssueId(), elementId),
                            "合同关键要件无依据时不得形成确定结论", P11ValidationSupport.FACT_REPAIR));
                }
            }
        }
    }

    private static void validateConditionalProjection(P11ValidationContext context, List<P11QualityIssue> out) {
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (conclusion == null || (conclusion.getConclusionType() != IssueConclusion.ConclusionType.CONDITIONAL
                    && conclusion.getConclusionType() != IssueConclusion.ConclusionType.UNDETERMINED)) continue;
            if (P11ValidationSupport.resultBlocks(context.resultProjection()).stream()
                    .flatMap(b -> b.statements().stream())
                    .anyMatch(row -> conclusion.getIssueId().equals(String.valueOf(row.get("issueId")))
                            && Set.of("SUPPORTIVE", "ADVERSE").contains(String.valueOf(row.get("conclusionType"))))) {
                out.add(blocker("CONTRACT_DOWNSTREAM_CERTAINTY_FROM_CONDITIONAL",
                        List.of(conclusion.getIssueId()), "条件性结论不得在成果层确定化",
                        P11ValidationSupport.RESULT_REPAIR));
            }
        }
    }

    private static CaseFact canonicalFact(P11ValidationContext context, String id) {
        return context.canonicalFacts().stream()
                .filter(f -> f != null && id.equals(f.getCaseFactId())).findFirst().orElse(null);
    }

    private static boolean contains(Set<CanonicalElementCode> codes, AnalysisElement element) {
        return codes.stream().anyMatch(code -> P11ValidationSupport.code(element, code));
    }

    private static String rowText(String projection, java.util.Map<String, Object> row) {
        return StructuredTextWalker.assertionText(projection, row);
    }

    private static boolean contract(P11ValidationContext context) {
        return context.elements().stream().anyMatch(e -> e != null && "CONTRACT".equalsIgnoreCase(e.getDomain()))
                || (context.session() != null && context.session().getOrganize() != null
                        && "CONTRACT".equalsIgnoreCase(context.session().getOrganize().getScenarioType()));
    }

    private static P11QualityIssue blocker(String code, List<String> ids, String message, String repair) {
        return P11ValidationSupport.blocker(code, ids, message, repair);
    }
}
