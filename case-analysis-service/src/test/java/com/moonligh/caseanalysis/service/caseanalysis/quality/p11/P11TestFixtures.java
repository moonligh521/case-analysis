package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.CanonicalLedgerAssembler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementValidator;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.PropositionLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.TabExecutionResult;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.CanonicalIssueAnalysisService;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSnapshotProjector;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public final class P11TestFixtures {
    private P11TestFixtures() {}

    public static CaseAnalysisSessionDocument clean(String domain) {
        boolean contract = "CONTRACT".equals(domain);
        String semantic = contract ? "PERFORMANCE" : "TORT_ACT";
        return fromProductionFacts(domain, semantic, List.of(
                material("raw-1", semantic, contract ? "设备已经交付" : "被告实施侵害", java.util.Map.of()),
                material("raw-2", semantic, contract ? "设备完成交付" : "被告实施碰撞", java.util.Map.of())));
    }

    static CaseAnalysisSessionDocument fromProductionFacts(
            String domain,
            String focusElementCode,
            List<CaseMaterialFactSet.CaseMaterialFact> materialFacts) {
        boolean contract = "CONTRACT".equals(domain);
        var organize = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot();
        organize.setScenarioType(domain);
        organize.setScenarioTypes(List.of(contract ? "SALE" : "PERSONAL_INJURY"));
        StandaloneInputPack frozen = new StandaloneInputPack(
                "session-1", "input-1", Instant.parse("2026-01-01T00:00:00Z"),
                "用户陈述：请求依法处理", "", "", "", "CASE_READY", List.of(),
                materialFacts,
                List.of(), List.of(), List.of(), List.of(), List.of());
        new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(), new PropositionLedgerCompiler(),
                new ElementLedgerCompiler(), new ElementValidator())
                .compileInto(frozen, "3", organize);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("session-1").factRevision(3L).issueRevision(7L).organize(organize).build();

        CanonicalIssueAnalysisService task4 = new CanonicalIssueAnalysisService(
                new IssueCandidateLibrary(), new ResearchQuestionFactory(),
                new AuthorityRefVerifier(), new IssueConclusionCompiler());
        task4.prepareP04(doc, List.of());
        var first = doc.getAnalysisIssues().get(0);
        String oldIssueId = first.getIssueId();
        first.setIssueId("issue-1");
        first.setDependsOnIssueIds(new ArrayList<>());
        AnalysisElement supported = organize.getElements().stream()
                .filter(e -> focusElementCode.equals(e.getElementCode())).findFirst().orElseThrow();
        first.setElementIds(List.of(supported.getElementId()));
        first.setElementCodes(List.of(focusElementCode));
        doc.getResearchQuestions().forEach(q -> {
            if (q.getIssueIds().remove(oldIssueId)) q.getIssueIds().add("issue-1");
        });
        List<DocumentPanelItem> statutes = List.of(
                statute("law-509", "第五百零九条"), statute("law-510", "第五百一十条"));
        doc.setStatuteHits(statutes);
        task4.executeResearch(doc);
        task4.compileP05(doc, List.of());
        new EvidenceSnapshotProjector().refresh(doc, statutes, List.of());
        organize.getCaseFacts().forEach(fact -> {
            if (doc.getEvidenceSnapshot().getEvidence().stream()
                    .anyMatch(e -> fact.getCaseFactId().equals(e.getEvidenceId()))) return;
            var evidence = new com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef();
            evidence.setEvidenceId(fact.getCaseFactId());
            evidence.setFactId(fact.getCaseFactId());
            evidence.setType("FACT");
            evidence.setOrigin("CANONICAL_LEDGER");
            evidence.setStatus("VERIFIED");
            evidence.setDisplayName(fact.getProposition());
            doc.getEvidenceSnapshot().getEvidence().add(evidence);
        });

        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setDoc(doc);
        new ResultProjectionOrchestrator().projectAll(pipeline);
        doc.setResults(pipeline.getResults());
        doc.setResultVersion(2);
        LinkedHashMap<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : List.of("judgment", "lawApply", "opinion", "evidence", "extend")) {
            ResultTabMeta tab = new ResultTabMeta();
            tab.setStatus("COMPLETED");
            tab.setOutcome(TabExecutionResult.MODEL_OK);
            tab.setRevisionId("7");
            meta.put(key, tab);
        }
        doc.setResultsMeta(meta);
        return doc;
    }

    static CaseMaterialFactSet.CaseMaterialFact material(
            String id, String type, String quote, java.util.Map<String, Object> payload) {
        java.util.Map<String, Object> structured = new java.util.LinkedHashMap<>(payload);
        structured.putIfAbsent("description", quote);
        return new CaseMaterialFactSet.CaseMaterialFact(
                id, type, "event", structured,
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "attachment-1", "材料.pdf", 1, 1, id, quote, "0.95")));
    }

    private static DocumentPanelItem statute(String id, String article) {
        DocumentPanelItem item = DocumentPanelItem.statute(
                "中华人民共和国民法典", article,
                "当事人应当依照法律和约定全面履行义务，并遵循诚信原则处理争议，保障各方合法权益。",
                null);
        item.setRetrievalHitId(id);
        item.setEffectiveness("现行有效");
        item.setTimeliness("现行有效");
        return item;
    }

    static AnalysisElement element(String id, String domain, String code, SupportStatus status) {
        AnalysisElement element = new AnalysisElement();
        element.setElementId(id);
        element.setDomain(domain);
        element.setScenarioCode("CORE");
        element.setElementCode(code);
        element.setSupportStatus(status);
        element.setInformationState(status == SupportStatus.SUPPORTED
                ? InformationState.MATERIAL_PROVEN : InformationState.MISSING);
        element.setSessionId("session-1");
        element.setRevision("3");
        element.setSourceRefs(List.of(source(id)));
        return element;
    }

    static CaseFact caseFact(String id, String semanticType, String proposition) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId(id);
        fact.setSemanticType(semanticType);
        fact.setProposition(proposition);
        fact.setStatus("PROVEN");
        fact.setInformationState(InformationState.MATERIAL_PROVEN);
        fact.setFactRevision("3");
        fact.setSourceRefs(List.of(source(id)));
        return fact;
    }

    static FactItem fact(String id, String predicate, String statement, String value) {
        FactItem fact = new FactItem();
        fact.setFactId(id);
        fact.setPredicate(predicate);
        fact.setStatement(statement);
        fact.setValue(value);
        fact.setStatus("VERIFIED");
        return fact;
    }

    static SourceRef source(String id) {
        return new SourceRef(
                "attachment-1", "材料.pdf", 1, 1, id, "原文", "0.9",
                SourceRefType.MATERIAL_SEGMENT, id);
    }

}
