package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11GuardStatus;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Authoritative P11 audit. Model output is advisory and can contribute warnings only. */
@Component
public class DeterministicP11Audit {
    private static final DeterministicP11Audit STANDARD = new DeterministicP11Audit();
    private final List<P11Validator> validators;

    public static DeterministicP11Audit standard() {
        return STANDARD;
    }

    public DeterministicP11Audit() {
        this(List.of(
                new StructuralValidator(),
                new ProvenanceValidator(),
                new ContractLogicValidator(),
                new TortLogicValidator(),
                new CounterfactualValidator()));
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DeterministicP11Audit(List<P11Validator> validators) {
        this.validators = validators == null ? List.of() : List.copyOf(validators);
    }

    public List<P11QualityIssue> audit(P11ValidationContext context) {
        List<P11QualityIssue> issues = new ArrayList<>();
        for (P11Validator validator : validators) {
            if (validator != null) issues.addAll(validator.validate(context));
        }
        return issues.stream().distinct().toList();
    }

    public CaseGuardResult apply(P11ValidationContext context, CaseGuardResult modelAudit) {
        CaseGuardResult guard = modelAudit == null ? new CaseGuardResult() : modelAudit;
        if (guard.getIssueItems() == null) guard.setIssueItems(new ArrayList<>());
        else guard.setIssueItems(new ArrayList<>(guard.getIssueItems()));
        if (guard.getIssues() == null) guard.setIssues(new ArrayList<>());
        else guard.setIssues(new ArrayList<>(guard.getIssues()));

        // P11 model audit is advisory. It cannot author a publication blocker.
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue != null) {
                issue.setSource("MODEL");
                if ("BLOCK".equalsIgnoreCase(issue.getSeverity())) {
                    issue.setSeverity("WARN");
                }
            }
        }
        guard.setIssues(new ArrayList<>(guard.getIssues().stream()
                .map(message -> message != null && message.trim().matches("(?i)^BLOCK[：:].*")
                        ? message.replaceFirst("(?i)^BLOCK[：:]", "WARNING:")
                        : message)
                .toList()));
        for (P11QualityIssue finding : audit(context)) {
            CaseGuardIssue issue = new CaseGuardIssue(
                    finding.code(),
                    finding.severity() == P11IssueSeverity.BLOCKER ? "BLOCK" : "WARN",
                    finding.relatedIds().isEmpty() ? null : finding.relatedIds().get(0),
                    finding.message());
            issue.setModule("P11");
            issue.setReRunHint(finding.repairStep());
            issue.setRelatedIds(finding.relatedIds());
            issue.setRepairStep(finding.repairStep());
            issue.setSource("DETERMINISTIC");
            guard.getIssueItems().add(issue);
            if (StringUtils.hasText(finding.message()) && !guard.getIssues().contains(finding.message())) {
                guard.getIssues().add(finding.message());
            }
        }
        P11IssueDeduplicator.normalize(guard);
        P11GuardStatus.apply(guard);
        return guard;
    }
}
