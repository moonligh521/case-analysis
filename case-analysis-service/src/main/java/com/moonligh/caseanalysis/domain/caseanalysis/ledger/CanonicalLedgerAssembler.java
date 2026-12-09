package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseFactBridge;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Owns canonical-ledger assembly and the one-way legacy CaseElementSlot projection. */
@Component
public class CanonicalLedgerAssembler {
    private final DomainRulePackRegistry registry;
    private final PropositionLedgerCompiler propositionCompiler;
    private final ElementLedgerCompiler elementCompiler;
    private final ElementValidator validator;
    private final Clock clock;

    public CanonicalLedgerAssembler(
            DomainRulePackRegistry registry,
            PropositionLedgerCompiler propositionCompiler,
            ElementLedgerCompiler elementCompiler,
            ElementValidator validator) {
        this(registry, propositionCompiler, elementCompiler, validator, Clock.systemUTC());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CanonicalLedgerAssembler(
            DomainRulePackRegistry registry,
            PropositionLedgerCompiler propositionCompiler,
            ElementLedgerCompiler elementCompiler,
            ElementValidator validator,
            Clock clock) {
        this.registry = java.util.Objects.requireNonNull(registry, "registry");
        this.propositionCompiler = java.util.Objects.requireNonNull(propositionCompiler, "propositionCompiler");
        this.elementCompiler = java.util.Objects.requireNonNull(elementCompiler, "elementCompiler");
        this.validator = java.util.Objects.requireNonNull(validator, "validator");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public void compileInto(String sessionId, String revision, CaseOrganizeSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        compileFacts(sessionId, revision, snapshot,
                snapshot.getCaseFacts() == null ? List.of() : snapshot.getCaseFacts());
    }

    public void compileInto(
            StandaloneInputPack frozenInput, String factRevision, CaseOrganizeSnapshot snapshot) {
        if (frozenInput == null) {
            throw new LegalAiException("P03_NOT_READY", "P03_NOT_READY: frozen StandaloneInputPack missing");
        }
        List<CaseFact> facts = CaseFactBridge.fromFrozenInput(frozenInput, snapshot, factRevision);
        snapshot.setCaseFacts(new ArrayList<>(facts));
        compileFacts(frozenInput.sessionId(), factRevision, snapshot, facts);
    }

    private void compileFacts(
            String sessionId, String revision, CaseOrganizeSnapshot snapshot, List<CaseFact> facts) {
        Instant compiledAt = Instant.now(clock);
        DomainRulePackRegistry.Resolution resolution =
                registry.resolveWithNotices(snapshot.getScenarioType(), snapshot.getScenarioTypes());
        List<AnalysisProposition> propositions =
                propositionCompiler.compile(sessionId, revision, facts, resolution.packs(), compiledAt);
        List<AnalysisElement> elements =
                elementCompiler.compile(sessionId, revision, facts, propositions, resolution.packs(), compiledAt);
        if ("UNRESOLVED".equals(snapshot.getScenarioType())) {
            elements = new ArrayList<>(elements);
            elements.add(unresolvedElement(sessionId, revision, compiledAt));
        }
        try {
            validator.requireValid(elements, propositions, facts);
        } catch (RuntimeException validation) {
            throw new LegalAiException(
                    "P03_NOT_READY", "P03_NOT_READY: canonical ledger validation failed: " + validation.getMessage());
        }
        snapshot.setPropositions(new ArrayList<>(propositions));
        snapshot.setElements(new ArrayList<>(elements));
        snapshot.setLedgerFactRevision(revision);
        snapshot.setRulePackNotices(new ArrayList<>(resolution.notices()));
        List<CaseElementSlot> projected = projectLegacySlots(elements, facts);
        if ("UNRESOLVED".equals(snapshot.getScenarioType())
                && snapshot.getElementSlots() != null
                && !snapshot.getElementSlots().isEmpty()) {
            List<CaseElementSlot> preserved = new ArrayList<>(snapshot.getElementSlots());
            preserved.addAll(projected);
            snapshot.setElementSlots(preserved);
        } else {
            snapshot.setElementSlots(projected);
        }
    }

    private static AnalysisElement unresolvedElement(String sessionId, String revision, Instant createdAt) {
        AnalysisElement row = new AnalysisElement();
        row.setElementId(LedgerIds.element(sessionId, revision, "UNRESOLVED", "SCENARIO_CLASSIFICATION"));
        row.setDomain("UNRESOLVED");
        row.setScenarioCode("UNRESOLVED");
        row.setElementCode("SCENARIO_CLASSIFICATION");
        row.setName("案件场景待确认");
        row.setImportance(Importance.CRITICAL);
        row.setSupportStatus(SupportStatus.UNKNOWN);
        row.setMissingFactQuestions(List.of("请确认案件所属法律关系及适用的合同、侵权或混合场景。"));
        row.setBurdenParty(BurdenParty.UNSURE);
        row.setBurdenType(BurdenType.UNSURE);
        row.setCurrentProofStrength(ProofStrength.NONE);
        row.setSessionId(sessionId);
        row.setRevision(revision);
        row.setCreatedAt(createdAt);
        row.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, null, "案件场景未解析", null,
                SourceRefType.RULE, "UNRESOLVED:SCENARIO_CLASSIFICATION")));
        return row;
    }

    private static List<CaseElementSlot> projectLegacySlots(
            List<AnalysisElement> elements, List<CaseFact> facts) {
        Map<String, CaseFact> factsById = facts.stream()
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toMap(CaseFact::getCaseFactId, Function.identity(), (a, b) -> a));
        List<CaseElementSlot> slots = new ArrayList<>();
        for (AnalysisElement element : elements) {
            CaseElementSlot slot = new CaseElementSlot();
            slot.setCode(element.getElementCode());
            slot.setDomain(element.getDomain());
            slot.setName(element.getName());
            slot.setStatus(switch (element.getSupportStatus()) {
                case SUPPORTED -> "CONFIRMED";
                case PARTIALLY_SUPPORTED, CONTESTED -> "CLUE";
                default -> "MISSING";
            });
            List<String> ids = new ArrayList<>();
            ids.addAll(element.getSupportingFactIds());
            ids.addAll(element.getContestedFactIds());
            slot.setFactRefs(ids.stream()
                    .distinct()
                    .map(factsById::get)
                    .filter(java.util.Objects::nonNull)
                    .map(CaseFactBridge::toCompatString)
                    .toList());
            slot.setImpact("CONTRACT".equals(element.getDomain())
                    ? "影响合同责任构成、抗辩及责任范围的后续分析。"
                    : "影响侵权责任构成、减免责及赔偿范围的后续分析。");
            slots.add(slot);
        }
        return slots;
    }
}
