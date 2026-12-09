package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Creates propositions only from normalized P03 facts; it performs no semantic invention. */
@Component
public class PropositionLedgerCompiler {
    private final Clock clock;

    public PropositionLedgerCompiler() {
        this(Clock.systemUTC());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PropositionLedgerCompiler(Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public List<AnalysisProposition> compile(List<CaseFact> facts, List<DomainRulePack> packs) {
        return compile("", "", facts, packs);
    }

    public List<AnalysisProposition> compile(
            String sessionId,
            String revision,
            List<CaseFact> facts,
            List<DomainRulePack> packs) {
        return compile(sessionId, revision, facts, packs, Instant.now(clock));
    }

    public List<AnalysisProposition> compile(
            String sessionId,
            String revision,
            List<CaseFact> facts,
            List<DomainRulePack> packs,
            Instant compiledAt) {
        List<AnalysisProposition> out = new ArrayList<>();
        Instant timestamp = compiledAt == null ? Instant.now(clock) : compiledAt;
        for (CaseFact fact : facts == null ? List.<CaseFact>of() : facts) {
            if (fact == null || !StringUtils.hasText(fact.getCaseFactId())
                    || !StringUtils.hasText(fact.getProposition())) {
                continue;
            }
            AnalysisProposition row = new AnalysisProposition();
            row.setPropositionId(LedgerIds.proposition(sessionId, revision, fact.getCaseFactId()));
            row.setText(fact.getProposition().trim());
            InformationState informationState = informationState(fact);
            row.setInformationState(informationState);
            row.setStatus(supportStatus(informationState, fact));
            if ("REJECTED".equals(upper(fact.getStatus()))) {
                row.setAdverseFactIds(List.of(fact.getCaseFactId()));
            } else {
                row.setSupportingFactIds(List.of(fact.getCaseFactId()));
            }
            row.setEvidenceIds(copy(fact.getEvidenceIds()));
            row.setBurdenParty(defaultBurdenParty(fact));
            row.setBurdenType(BurdenType.ASSERTION);
            row.setCurrentProofStrength(proofStrength(informationState));
            row.setSessionId(sessionId);
            row.setRevision(revision);
            row.setCreatedAt(timestamp);
            List<SourceRef> refs = new ArrayList<>(fact.getSourceRefs() == null ? List.of() : fact.getSourceRefs());
            if (refs.isEmpty()) refs.add(new SourceRef(
                    null, null, null, null, fact.getCaseFactId(), fact.getProposition(), null,
                    SourceRefType.UPSTREAM_OBJECT, fact.getCaseFactId()));
            row.setSourceRefs(refs);
            out.add(row);
        }
        return List.copyOf(out);
    }

    private static InformationState informationState(CaseFact fact) {
        if (fact.getInformationState() != null) {
            return fact.getInformationState();
        }
        String status = upper(fact.getStatus());
        if ("CONFLICTING".equals(status) || "CONTESTED".equals(status)) {
            return InformationState.CONTESTED;
        }
        if ("LAWYER_CONFIRMED".equals(status)) {
            return InformationState.LAWYER_CONFIRMED;
        }
        if ("PROVEN".equals(status) || "VERIFIED".equals(status)) {
            return InformationState.MATERIAL_PROVEN;
        }
        if ("USER_ASSERTION".equals(upper(fact.getSourceType())) || "CLAIMED".equals(status)) {
            return InformationState.USER_STATED;
        }
        if ("INFERRED".equals(status) || "AI".equals(upper(fact.getSourceType()))) {
            return InformationState.INFERRED;
        }
        return InformationState.MISSING;
    }

    private static SupportStatus supportStatus(InformationState state, CaseFact fact) {
        if ("REJECTED".equals(upper(fact.getStatus()))) return SupportStatus.UNSUPPORTED;
        return switch (state) {
            case MATERIAL_PROVEN, LAWYER_CONFIRMED -> SupportStatus.SUPPORTED;
            case USER_STATED -> SupportStatus.PARTIALLY_SUPPORTED;
            case CONTESTED -> SupportStatus.CONTESTED;
            case INFERRED -> SupportStatus.UNKNOWN;
            case MISSING -> SupportStatus.UNSUPPORTED;
        };
    }

    private static ProofStrength proofStrength(InformationState state) {
        return switch (state) {
            case MATERIAL_PROVEN, LAWYER_CONFIRMED -> ProofStrength.STRONG;
            case USER_STATED -> ProofStrength.WEAK;
            case CONTESTED -> ProofStrength.CONTESTED;
            case INFERRED, MISSING -> ProofStrength.NONE;
        };
    }

    private static BurdenParty defaultBurdenParty(CaseFact fact) {
        return switch (upper(fact.getOwner())) {
            case "PLAINTIFF", "OUR_SIDE" -> BurdenParty.OUR_SIDE;
            case "DEFENDANT", "OTHER_SIDE" -> BurdenParty.OTHER_SIDE;
            case "THIRD_PARTY" -> BurdenParty.THIRD_PARTY;
            default -> BurdenParty.UNSURE;
        };
    }

    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
