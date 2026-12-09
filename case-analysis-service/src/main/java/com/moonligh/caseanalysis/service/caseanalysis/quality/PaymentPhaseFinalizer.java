package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.util.StringUtils;

public final class PaymentPhaseFinalizer {
    private PaymentPhaseFinalizer() {}

    public record Result(boolean paymentPhaseFinalized, int paymentPhaseAncillaryTextRemovedCount) {}

    public static Result finalizeSnapshot(CaseOrganizeSnapshot snap) {
        if (snap == null || snap.getPaymentPhases() == null || snap.getPaymentPhases().isEmpty()) {
            return new Result(false, 0);
        }
        int removed = 0;
        LinkedHashMap<String, ContractPaymentPhase> byPhase = new LinkedHashMap<>();
        for (ContractPaymentPhase phase : snap.getPaymentPhases()) {
            if (phase == null) continue;
            String before = phase.getConditions();
            ContractClauseAtomizer.atomize(phase);
            if (StringUtils.hasText(before) && !before.equals(phase.getConditions())) removed++;
            String key = StringUtils.hasText(phase.getPhase())
                    ? PaymentPhaseLedger.canonicalClause(phase.getPhase()) : ("anon-" + byPhase.size());
            if (StringUtils.hasText(phase.getPhase())) phase.setPhase(key);
            ContractPaymentPhase current = byPhase.get(key);
            if (current == null) byPhase.put(key, phase);
            else PaymentPhaseLedger.fillBlank(current, phase);
        }
        snap.setPaymentPhases(new ArrayList<>(byPhase.values()));
        byPhase.values().forEach(ContractClauseAtomizer::atomize);
        return new Result(true, removed);
    }
}
