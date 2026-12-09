package com.moonligh.caseanalysis.service.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimCertainty;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ContractValidation;
import com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportRelation;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 校验事实、法源、反向依据。DETERMINATE 必须绑定确认事实、锚点和适格法源。 */
@Component
public class ClaimSupportContractValidator {

    public record Check(ClaimSupportContract contract, List<String> codes) {}

    public ClaimSupportContract validate(ClaimSupportContract contract, List<FactCoverageItem> coverage) {
        return evaluate(contract, coverage).contract();
    }

    public Check evaluate(ClaimSupportContract contract, List<FactCoverageItem> coverage) {
        if (contract == null) {
            throw new IllegalArgumentException("contract 不能为空");
        }
        List<String> codes = new ArrayList<>();
        Set<String> confirmed = coverage == null
                ? Set.of()
                : coverage.stream()
                        .filter(item -> item.state() == EvidenceState.CONFIRMED && !item.anchors().isEmpty())
                        .map(FactCoverageItem::factId)
                        .collect(Collectors.toSet());
        boolean hasConfirmedFact = contract.factIds().stream().anyMatch(confirmed::contains);
        boolean hasAuthority = contract.authorityEdges().stream()
                .anyMatch(edge -> edge.relation() == SupportRelation.SUPPORTS);
        boolean partialOnly = contract.authorityEdges().stream()
                .anyMatch(edge -> edge.relation() == SupportRelation.PARTIALLY_SUPPORTS)
                && !hasAuthority;
        boolean unansweredCounter = contract.counterAuthorityEdges().stream()
                .anyMatch(edge -> edge.relation() == SupportRelation.CONTRADICTS
                        || edge.relation() == SupportRelation.LIMITS);

        if (contract.certainty() == ClaimCertainty.DETERMINATE) {
            if (!hasConfirmedFact) {
                codes.add("FACT_EVIDENCE_MISSING");
            }
            if (!hasAuthority || partialOnly) {
                codes.add("AUTHORITY_NOT_SUPPORTING_CLAIM");
            }
        }
        if (unansweredCounter) {
            codes.add("COUNTER_AUTHORITY_UNADDRESSED");
        }
        ContractValidation validation = codes.isEmpty()
                ? (contract.certainty() == ClaimCertainty.CONDITIONAL ? ContractValidation.LIMITED : ContractValidation.PASS)
                : ContractValidation.BLOCKED;
        if (contract.certainty() == ClaimCertainty.INSUFFICIENT_EVIDENCE) {
            validation = ContractValidation.LIMITED;
            codes.clear();
        }
        ClaimSupportContract checked = new ClaimSupportContract(
                contract.contractId(),
                contract.matter(),
                contract.sessionId(),
                contract.revision(),
                contract.snapshotId(),
                contract.claimId(),
                contract.claimText(),
                codes.contains("FACT_EVIDENCE_MISSING") && contract.certainty() == ClaimCertainty.DETERMINATE
                        ? ClaimCertainty.INSUFFICIENT_EVIDENCE
                        : contract.certainty(),
                contract.propositionIds(),
                contract.factIds(),
                contract.authorityEdges(),
                contract.counterAuthorityEdges(),
                contract.assumptions(),
                contract.applicabilityAt(),
                validation,
                contract.ruleBundleId(),
                "");
        return new Check(checked, List.copyOf(codes));
    }
}
