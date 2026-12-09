package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementValidator;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.PropositionLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialAttachmentRef;
import com.moonligh.caseanalysis.material.MaterialAtomicFact;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.MaterialScope;
import com.moonligh.caseanalysis.service.caseanalysis.CanonicalIssueAnalysisService;
import com.moonligh.caseanalysis.service.caseanalysis.StandaloneInputPackAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.DeterministicP11Audit;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11ValidationContext;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import com.moonligh.caseanalysis.service.p01p02.ConfirmedMaterialFactSetExtractor;
import com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate;
import com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService;
import com.moonligh.caseanalysis.service.p01p02.P02MaterialFieldExtractionService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Deterministic production-chain adapter. Only OCR/P02/retrieval boundaries are frozen;
 * P01/P02 scoring and P03-P11 compilation, validation, projection and audit are production code.
 */
public final class DeterministicGoldCaseExecutionAdapter implements GoldCaseExecutionPort {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-09T00:00:00Z"), ZoneOffset.UTC);

    @Override
    public GoldCaseActualSnapshot execute(GoldCaseInput goldCase) {
        List<P01MaterialExtractionService.Result> p01Results = extractP01(goldCase);
        List<P01MaterialExtractionService.Anchor> p01 = p01Results.stream()
                .flatMap(result -> result.anchors().stream()).toList();
        List<MaterialFieldCandidate> candidates = extractP02(goldCase);
        var frozenInput = assembleFrozenInput(goldCase);

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setScenarioType(goldCase.domain());
        organize.setScenarioTypes(goldCase.scenarioCodes());
        new com.moonligh.caseanalysis.domain.caseanalysis.ledger.CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(CLOCK),
                new ElementLedgerCompiler(CLOCK),
                new ElementValidator())
                .compileInto(frozenInput, "1", organize);

        EvidenceSnapshot evidence = new EvidenceSnapshot();
        evidence.setSnapshotId("gold-evidence-" + goldCase.caseId());
        evidence.setSessionId(goldCase.caseId());
        evidence.setSourceRevision("1");
        evidence.setHash("gold-fixture-v1");
        evidence.setEvidence(organize.getCaseFacts().stream().map(fact -> {
            EvidenceRef ref = new EvidenceRef();
            ref.setEvidenceId(fact.getCaseFactId());
            ref.setFactId(fact.getCaseFactId());
            ref.setType("FACT");
            ref.setOrigin("P03");
            ref.setStatus("VERIFIED");
            ref.setUsableFor(List.of("P06", "P07", "P08", "P09", "P10"));
            return ref;
        }).toList());

        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId(goldCase.caseId())
                .factRevision(1L)
                .issueRevision(1L)
                .organize(organize)
                .evidenceSnapshot(evidence)
                .build();
        doc.setStatuteHits(authorityHits(goldCase, "NORMATIVE"));
        doc.setCaseHits(authorityHits(goldCase, "CASE"));
        CanonicalIssueAnalysisService issueService = new CanonicalIssueAnalysisService(
                new IssueCandidateLibrary(),
                new ResearchQuestionFactory(),
                new AuthorityRefVerifier(),
                new IssueConclusionCompiler());
        issueService.compileCurrentRevision(doc);

        CaseAnalysisContext pipeline = new CaseAnalysisContext();
        pipeline.setSessionId(goldCase.caseId());
        pipeline.setDoc(doc);
        new ResultProjectionOrchestrator().projectAll(pipeline);
        doc.setResults(pipeline.getResults());

        var p11 = new ArrayList<>(
                DeterministicP11Audit.standard().audit(P11ValidationContext.from(doc)));
        for (String mutation : goldCase.executionFixture().p11Mutations() == null
                ? List.<String>of() : goldCase.executionFixture().p11Mutations()) {
            if ("DROP_CONCLUSION_AUTHORITY_TOPOLOGY".equals(mutation)
                    && !doc.getAuthorityRefs().isEmpty()) {
                var authority = doc.getAuthorityRefs().get(0);
                var affected = doc.getAuthorityRefs().stream()
                        .filter(row -> authority.getRetrievalHitId().equals(row.getRetrievalHitId()))
                        .toList();
                var originalIssueIds =
                        new java.util.IdentityHashMap<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef, List<String>>();
                affected.forEach(row -> originalIssueIds.put(row, List.copyOf(row.getIssueIds())));
                affected.forEach(row -> row.setIssueIds(List.of()));
                p11.addAll(DeterministicP11Audit.standard().audit(P11ValidationContext.from(doc)));
                affected.forEach(row -> row.setIssueIds(originalIssueIds.get(row)));
            }
        }
        return new GoldCaseActualSnapshot(
                p01, candidates,
                organize.getCaseFacts(), organize.getPropositions(), organize.getElements(),
                doc.getAnalysisIssues(), doc.getResearchQuestions(), doc.getAuthorityRefs(),
                doc.getIssueConclusions(), doc.getEvidenceMatrix(), p11.stream().distinct().toList());
    }

    private static List<P01MaterialExtractionService.Result> extractP01(GoldCaseInput goldCase) {
        P01MaterialExtractionService extraction = new P01MaterialExtractionService();
        List<P01MaterialExtractionService.Result> found = new ArrayList<>();
        for (CaseAnalysisGoldCase.ConfirmedMaterial material : goldCase.input().confirmedOcr()) {
            List<P01MaterialExtractionService.ConfirmedPage> pages = material.pages().stream()
                    .map(page -> new P01MaterialExtractionService.ConfirmedPage(
                            page.pageNo(), page.text(), page.status()))
                    .toList();
            found.add(extraction.extractConfirmed(
                    goldCase.caseId(), material.materialId(), material.fileName(), pages));
        }
        return List.copyOf(found);
    }

    private static List<MaterialFieldCandidate> extractP02(GoldCaseInput goldCase) {
        P02MaterialFieldExtractionService extraction = new P02MaterialFieldExtractionService();
        List<MaterialFieldCandidate> found = new ArrayList<>();
        for (CaseAnalysisGoldCase.ConfirmedMaterial material : goldCase.input().confirmedOcr()) {
            found.addAll(extraction.extractConfirmed(
                    goldCase.caseId(),
                    material.materialId(),
                    material.fileName(),
                    material.pages().stream()
                            .map(page -> new P01MaterialExtractionService.ConfirmedPage(
                                    page.pageNo(), page.text(), page.status()))
                            .toList()));
        }
        return List.copyOf(found);
    }

    private static com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack assembleFrozenInput(
            GoldCaseInput goldCase) {
        List<ConfirmedMaterialFactSetExtractor.ConfirmedMaterial> rawMaterials =
                goldCase.input().confirmedOcr().stream()
                        .map(material -> new ConfirmedMaterialFactSetExtractor.ConfirmedMaterial(
                                material.materialId(),
                                material.fileName(),
                                material.pages().stream()
                                        .map(page -> new P01MaterialExtractionService.ConfirmedPage(
                                                page.pageNo(), page.text(), page.status()))
                                        .toList()))
                        .toList();
        CaseMaterialFactSet factSet = new ConfirmedMaterialFactSetExtractor()
                .extract(goldCase.caseId(), goldCase.input().analysisFocus(), rawMaterials);
        List<MaterialArtifact> artifacts = goldCase.input().confirmedOcr().stream()
                .map(material -> GoldMaterialFixture.artifact(material))
                .toList();
        MaterialArtifactQuery artifactQuery = new GoldMaterialFixture.Artifacts(artifacts);
        MaterialFactQuery factQuery = new GoldMaterialFixture.Facts(factSet);
        StandaloneInputPackAssembler assembler =
                new StandaloneInputPackAssembler(artifactQuery, factQuery, CLOCK);

        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary(goldCase.input().summary());
        sync.setAnalysisFocus(goldCase.input().analysisFocus());
        sync.setOurRole(goldCase.input().ourRole());
        sync.setGoal(goldCase.input().goal());
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId(goldCase.caseId())
                .inputRevision(1L)
                .attachmentIds(artifacts.stream().map(MaterialArtifact::attachmentId).toList())
                .sync(sync)
                .build();
        return assembler.assemble(doc);
    }

    private static List<DocumentPanelItem> authorityHits(GoldCaseInput goldCase, String type) {
        List<DocumentPanelItem> rows = new ArrayList<>();
        for (CaseAnalysisGoldCase.AuthorityHit hit : goldCase.executionFixture().authorityHits()) {
            if (!type.equals(hit.authorityType())) continue;
            DocumentPanelItem item = new DocumentPanelItem();
            item.setRetrievalHitId(hit.retrievalHitId());
            if ("NORMATIVE".equals(type)) {
                item.setName(hit.title());
                item.setArticleNo(hit.articleOrCaseNo());
                item.setTimeliness(hit.effectiveStatus());
                item.setEffectiveness(hit.effectiveStatus());
                item.setContent(hit.textAnchor());
            } else {
                item.setTitle(hit.title());
                item.setCaseNo(hit.articleOrCaseNo());
                item.setDecisionDate(hit.effectiveStatus());
                item.setCourt("冻结样本法院");
                item.setCourtOpinion(hit.textAnchor());
            }
            rows.add(item);
        }
        return List.copyOf(rows);
    }
}
