package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchExecutionService;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Canonical P04/P05 coordinator. It deliberately does not run or clear P06-P11. */
@Component
public class CanonicalIssueAnalysisService {
    private final IssueCandidateLibrary issueLibrary;
    private final ResearchQuestionFactory questionFactory;
    private final AuthorityRefVerifier authorityVerifier;
    private final IssueConclusionCompiler conclusionCompiler;
    private final ResearchExecutionService researchExecutionService;

    public CanonicalIssueAnalysisService(
            IssueCandidateLibrary issueLibrary,
            ResearchQuestionFactory questionFactory,
            AuthorityRefVerifier authorityVerifier,
            IssueConclusionCompiler conclusionCompiler) {
        this(issueLibrary, questionFactory, authorityVerifier, conclusionCompiler, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CanonicalIssueAnalysisService(
            IssueCandidateLibrary issueLibrary,
            ResearchQuestionFactory questionFactory,
            AuthorityRefVerifier authorityVerifier,
            IssueConclusionCompiler conclusionCompiler,
            ResearchExecutionService researchExecutionService) {
        this.issueLibrary = issueLibrary;
        this.questionFactory = questionFactory;
        this.authorityVerifier = authorityVerifier;
        this.conclusionCompiler = conclusionCompiler;
        this.researchExecutionService = researchExecutionService;
    }

    public void compileCurrentRevision(CaseAnalysisSessionDocument doc) {
        prepareP04(doc, doc.getDisputes());
        executeResearch(doc);
        compileP05(doc, doc.getDisputes());
    }

    /** P04 only: activate canonical issues/RQs and bind them to the editable display rows. */
    public void prepareP04(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> displayItems) {
        requireCurrentCanonicalLedger(doc);
        String revision = currentIssueRevision(doc);
        List<AnalysisElement> elements = doc.getOrganize().getElements();
        List<AnalysisIssue> issues = issueLibrary.activate(elements, doc.getSessionId(), revision);
        List<ResearchQuestion> questions = questionFactory.create(issues, doc.getSessionId(), revision);
        doc.setAnalysisIssues(issues);
        doc.setResearchQuestions(questions);
        bindIssuesToDisplay(doc, displayItems);
    }

    /** Compatibility path for callers which already froze retrieval hits on the session. */
    public void executeResearch(CaseAnalysisSessionDocument doc) {
        if (researchExecutionService != null) {
            ResearchExecutionService.Batch batch = researchExecutionService.execute(
                    doc, doc.getResearchQuestions(), doc.getSessionId(), currentIssueRevision(doc));
            doc.setResearchQuestions(new ArrayList<>(batch.questions()));
            doc.setAuthorityRefs(new ArrayList<>(batch.auditRefs()));
            return;
        }
        String revision = currentIssueRevision(doc);
        Map<String, AuthorityRef> auditById = new LinkedHashMap<>();
        for (ResearchQuestion question : safe(doc.getResearchQuestions())) {
            AuthorityRefVerifier.Verification verification = authorityVerifier.verify(
                    question,
                    () -> doc.getStatuteHits() == null ? List.of() : doc.getStatuteHits(),
                    () -> doc.getCaseHits() == null ? List.of() : doc.getCaseHits(),
                    event -> { },
                    doc.getSessionId(),
                    revision);
            replaceQuestion(doc.getResearchQuestions(), verification.question());
            for (AuthorityRef ref : verification.auditRefs()) {
                String key = ref.getRqId() + "|" + ref.getRetrievalHitId() + "|" + ref.getValidationStatus();
                auditById.putIfAbsent(key, ref);
            }
        }
        doc.setAuthorityRefs(new ArrayList<>(auditById.values()));
    }

    /** P05 only: compile authoritative conclusions and project, never replace model elaboration/display fields. */
    public void compileP05(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> displayItems) {
        requireCurrentCanonicalLedger(doc);
        String revision = currentIssueRevision(doc);
        List<AnalysisElement> elements = doc.getOrganize().getElements();
        List<IssueConclusion> conclusions = new ArrayList<>();
        Map<String, CaseDisputeItem> displayByIssue = safe(displayItems).stream()
                .filter(item -> item.getCanonicalIssueId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        CaseDisputeItem::getCanonicalIssueId, item -> item, (left, right) -> left, LinkedHashMap::new));
        Map<String, IssueConclusion.ConclusionType> dependencyTypes = new LinkedHashMap<>();
        for (AnalysisIssue issue : topologicalIssues(activeIssues(doc))) {
            IssueConclusion deterministic = conclusionCompiler.compile(
                    issue,
                    elements,
                    doc.getResearchQuestions(),
                    doc.getAuthorityRefs(),
                    null,
                    doc.getSessionId(),
                    revision,
                    dependencyTypes);
            CaseDisputeItem display = displayByIssue.get(issue.getIssueId());
            IssueConclusion compiled = display == null ? deterministic : conclusionCompiler.compile(
                    issue,
                    elements,
                    doc.getResearchQuestions(),
                    doc.getAuthorityRefs(),
                    narrativeDraft(display, deterministic.getConclusionType()),
                    doc.getSessionId(),
                    revision,
                    dependencyTypes);
            conclusions.add(compiled);
            dependencyTypes.put(issue.getIssueId(), compiled.getConclusionType());
        }
        doc.setIssueConclusions(conclusions);
        attachClaimSupportContracts(doc);
        projectConclusionFields(displayItems, conclusions);
    }

    private void attachClaimSupportContracts(CaseAnalysisSessionDocument doc) {
        if (doc.getFactCoverageReport() == null && doc.getOrganize() != null) {
            String revision = currentIssueRevision(doc);
            doc.setFactCoverageReport(new com.moonligh.caseanalysis.service.caseanalysis.support.FactCoverageAssembler()
                    .assembleFromOrganize(
                            revision,
                            doc.getSessionId() == null ? revision : doc.getSessionId() + "-snap",
                            doc.getOrganize()));
        }
        doc.setClaimSupportContracts(new com.moonligh.caseanalysis.service.caseanalysis.support.ClaimSupportContractAssembler()
                .assemble(doc));
    }

    /**
     * Final display gate. Any row introduced by coverage/padding becomes a title-backed
     * USER_ADDED issue before it can be persisted or shown.
     */
    public void finalizeDisplay(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> finalRows) {
        requireCurrentCanonicalLedger(doc);
        List<CaseDisputeItem> rows = new ArrayList<>(safe(finalRows));
        Map<String, AnalysisIssue> activeById = activeIssues(doc).stream()
                .collect(java.util.stream.Collectors.toMap(
                        AnalysisIssue::getIssueId, issue -> issue, (left, right) -> left, LinkedHashMap::new));
        List<AnalysisIssue> issues = new ArrayList<>(safe(doc.getAnalysisIssues()));
        for (CaseDisputeItem row : rows) {
            AnalysisIssue bound = activeById.get(row.getCanonicalIssueId());
            if (bound != null) continue;
            AnalysisIssue template = templateIssue(doc, row);
            issues.add(template);
            activeById.put(template.getIssueId(), template);
            row.setCanonicalIssueId(template.getIssueId());
        }
        doc.setAnalysisIssues(issues);
        doc.setDisputes(rows);
        rebuildResearchAndConclusions(doc);
        validateDisplayReady(doc);
    }

    /** VERIFIED-only retrieval projection grouped by canonical issue for existing P05 payloads. */
    public List<Map<String, Object>> retrievalProjection(CaseAnalysisSessionDocument doc) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CaseDisputeItem item : safe(doc.getDisputes())) {
            if (item == null || item.getCanonicalIssueId() == null) continue;
            List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> statutes = new ArrayList<>();
            List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> cases = new ArrayList<>();
            for (AuthorityRef ref : safe(doc.getAuthorityRefs())) {
                if (ref.getValidationStatus() != AuthorityRef.ValidationStatus.VERIFIED
                        || ref.getIssueIds() == null
                        || !ref.getIssueIds().contains(item.getCanonicalIssueId())) continue;
                com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem hit =
                        new com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem();
                hit.setRetrievalHitId(ref.getRetrievalHitId());
                if (ref.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE) {
                    hit.setName(ref.getTitle());
                    hit.setArticleNo(ref.getArticleOrCaseNo());
                    hit.setContent(ref.getTextAnchor());
                    hit.setTimeliness(ref.getEffectiveStatus());
                    hit.setEffectiveness(ref.getEffectiveStatus());
                    statutes.add(hit);
                } else {
                    hit.setTitle(ref.getTitle());
                    hit.setCaseNo(ref.getArticleOrCaseNo());
                    hit.setSummary(ref.getTextAnchor());
                    hit.setDecisionDate(ref.getEffectiveStatus());
                    cases.add(hit);
                }
            }
            Map<String, Object> hitMap = new LinkedHashMap<>();
            hitMap.put("statutes", statutes);
            hitMap.put("cases", cases);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.getId());
            row.put("disputeId", item.getId());
            row.put("title", item.getTitle());
            row.put("query", primaryQuery(doc, item.getCanonicalIssueId()));
            row.put("caseQuery", counterQuery(doc, item.getCanonicalIssueId()));
            row.put("hits", hitMap);
            rows.add(row);
        }
        return rows;
    }

    public void regenerateIssue(CaseAnalysisSessionDocument doc, String issueId) {
        requireCurrentCanonicalLedger(doc);
        Map<String, AnalysisIssue> byId = new LinkedHashMap<>();
        for (AnalysisIssue issue : safe(doc.getAnalysisIssues())) byId.put(issue.getIssueId(), issue);
        if (!byId.containsKey(issueId)) throw new IllegalArgumentException("unknown canonical issueId: " + issueId);
        Set<String> affected = new LinkedHashSet<>(List.of(issueId));
        boolean changed;
        do {
            changed = false;
            for (AnalysisIssue issue : byId.values()) {
                if (issue.getDependsOnIssueIds().stream().anyMatch(affected::contains)
                        && affected.add(issue.getIssueId())) changed = true;
            }
        } while (changed);

        Map<String, IssueConclusion> conclusions = new LinkedHashMap<>();
        Map<String, IssueConclusion.ConclusionType> dependencyTypes = new LinkedHashMap<>();
        for (IssueConclusion conclusion : safe(doc.getIssueConclusions())) {
            conclusions.put(conclusion.getIssueId(), conclusion);
            dependencyTypes.put(conclusion.getIssueId(), conclusion.getConclusionType());
        }
        String revision = String.valueOf(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        for (AnalysisIssue issue : topologicalIssues(byId.values().stream()
                .filter(candidate -> affected.contains(candidate.getIssueId())).toList())) {
            String affectedId = issue.getIssueId();
            conclusions.put(affectedId, conclusionCompiler.compile(
                    issue,
                    doc.getOrganize().getElements(),
                    doc.getResearchQuestions(),
                    doc.getAuthorityRefs(),
                    null,
                    doc.getSessionId(),
                    revision,
                    dependencyTypes));
            dependencyTypes.put(affectedId, conclusions.get(affectedId).getConclusionType());
        }
        doc.setIssueConclusions(new ArrayList<>(conclusions.values()));
    }

    public AnalysisIssue addUserIssue(
            CaseAnalysisSessionDocument doc,
            String title,
            List<String> elementIds,
            List<String> factIds) {
        requireCurrentCanonicalLedger(doc);
        if (!org.springframework.util.StringUtils.hasText(title)) {
            throw new IllegalArgumentException("user issue title is required");
        }
        Set<String> validElements = doc.getOrganize().getElements().stream()
                .map(AnalysisElement::getElementId).collect(java.util.stream.Collectors.toSet());
        if (elementIds != null && !validElements.containsAll(elementIds)) {
            throw new IllegalArgumentException("user issue contains unresolved canonical elementIds");
        }
        Set<String> validFacts = canonicalFactIds(doc.getOrganize().getElements());
        if (factIds != null && !validFacts.containsAll(factIds)) {
            throw new IllegalArgumentException("user issue contains unresolved canonical factIds");
        }
        String revision = currentIssueRevision(doc);
        AnalysisIssue issue = new AnalysisIssue();
        List<String> resolvedElements = elementIds == null ? List.of() : elementIds;
        issue.setIssueId(stableUserIssueId(doc.getSessionId(), revision, title, resolvedElements));
        issue.setTitle(title.endsWith("？") || title.endsWith("?") ? title : title + "？");
        issue.setDomain(doc.getOrganize().getScenarioType());
        issue.setRole(AnalysisIssue.Role.SECONDARY);
        issue.setDecisionImpact(AnalysisIssue.DecisionImpact.MEDIUM);
        issue.setElementIds(new ArrayList<>(resolvedElements));
        issue.setFactIds(new ArrayList<>(factIds == null ? List.of() : factIds));
        issue.setStatus(AnalysisIssue.Status.USER_ADDED);
        issue.setSessionId(doc.getSessionId());
        issue.setRevision(revision);
        issue.setCreatedAt(Instant.now());
        List<AnalysisIssue> issues = new ArrayList<>(safe(doc.getAnalysisIssues()));
        issues.add(issue);
        doc.setAnalysisIssues(issues);
        rebuildResearchAndConclusions(doc);
        return issue;
    }

    public void disableIssue(CaseAnalysisSessionDocument doc, String issueId) {
        AnalysisIssue issue = requireIssue(doc, issueId);
        issue.setStatus(AnalysisIssue.Status.INACTIVE);
        rebuildResearchAndConclusions(doc);
    }

    public AnalysisIssue mergeIssues(
            CaseAnalysisSessionDocument doc, String leftIssueId, String rightIssueId, String title) {
        requireIssue(doc, leftIssueId);
        requireIssue(doc, rightIssueId);
        if (leftIssueId.equals(rightIssueId)) {
            throw new LegalAiException("P05_NOT_READY", "P05_NOT_READY: merge sources must be distinct");
        }
        List<AnalysisIssue> originalIssues = new ArrayList<>(safe(doc.getAnalysisIssues()));
        Set<String> mergeIds = Set.of(leftIssueId, rightIssueId);
        Set<String> descendants = descendantIds(originalIssues, mergeIds);
        List<AnalysisIssue> issues = originalIssues.stream()
                .map(CanonicalIssueAnalysisService::copyIssue)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        AnalysisIssue left = issues.stream().filter(issue -> leftIssueId.equals(issue.getIssueId()))
                .findFirst().orElseThrow();
        AnalysisIssue right = issues.stream().filter(issue -> rightIssueId.equals(issue.getIssueId()))
                .findFirst().orElseThrow();
        left.setStatus(AnalysisIssue.Status.STALE);
        right.setStatus(AnalysisIssue.Status.STALE);
        AnalysisIssue merged = new AnalysisIssue();
        String revision = currentIssueRevision(doc);
        merged.setIssueId(stableUserIssueId(
                doc.getSessionId(), revision, title, List.of(leftIssueId, rightIssueId)));
        merged.setTitle(questionTitle(title));
        merged.setDomain(java.util.Objects.equals(left.getDomain(), right.getDomain())
                ? left.getDomain() : doc.getOrganize().getScenarioType());
        merged.setScenarioCode(java.util.Objects.equals(left.getScenarioCode(), right.getScenarioCode())
                ? left.getScenarioCode() : null);
        merged.setElementCodes(union(left.getElementCodes(), right.getElementCodes()));
        merged.setRole(mergedRole(left.getRole(), right.getRole()));
        merged.setDecisionImpact(left.getDecisionImpact().ordinal() <= right.getDecisionImpact().ordinal()
                ? left.getDecisionImpact() : right.getDecisionImpact());
        merged.setElementIds(union(left.getElementIds(), right.getElementIds()));
        merged.setDependsOnIssueIds(union(left.getDependsOnIssueIds(), right.getDependsOnIssueIds()).stream()
                .filter(id -> !mergeIds.contains(id))
                .filter(id -> !descendants.contains(id))
                .distinct()
                .toList());
        merged.setFactIds(union(left.getFactIds(), right.getFactIds()));
        merged.setStatus(AnalysisIssue.Status.USER_ADDED);
        merged.setSessionId(doc.getSessionId());
        merged.setRevision(revision);
        merged.setCreatedAt(Instant.now());
        issues.add(merged);
        for (AnalysisIssue issue : issues) {
            if (issue == left || issue == right || issue == merged) continue;
            LinkedHashSet<String> dependencies = new LinkedHashSet<>();
            for (String dependency : issue.getDependsOnIssueIds()) {
                dependencies.add(dependency.equals(leftIssueId) || dependency.equals(rightIssueId)
                        ? merged.getIssueId() : dependency);
            }
            dependencies.remove(issue.getIssueId());
            issue.setDependsOnIssueIds(new ArrayList<>(dependencies));
        }
        try {
            topologicalIssues(issues.stream().filter(issue ->
                    issue.getStatus() == AnalysisIssue.Status.ACTIVE
                            || issue.getStatus() == AnalysisIssue.Status.USER_ADDED).toList());
            doc.setAnalysisIssues(issues);
            rebuildResearchAndConclusions(doc);
        } catch (RuntimeException error) {
            doc.setAnalysisIssues(originalIssues);
            throw new LegalAiException(
                    "P05_NOT_READY", "P05_NOT_READY: issue merge cannot contract dependency DAG");
        }
        return merged;
    }

    /** Called after the issue revision was advanced; old objects become stale and current rows are rebound. */
    public void rebindAfterRevisionAdvance(CaseAnalysisSessionDocument doc, String targetIssueId) {
        requireCurrentCanonicalLedger(doc);
        List<IssueConclusion> previousConclusions = new ArrayList<>(safe(doc.getIssueConclusions()));
        List<AnalysisIssue> rebound = new ArrayList<>();
        boolean found = false;
        for (AnalysisIssue old : safe(doc.getAnalysisIssues())) {
            AnalysisIssue.Status prior = old.getStatus();
            if (java.util.Objects.equals(old.getIssueId(), targetIssueId)) found = true;
            old.setStatus(AnalysisIssue.Status.STALE);
            AnalysisIssue current = copyIssue(old);
            current.setStatus(prior);
            current.setRevision(currentIssueRevision(doc));
            rebound.add(current);
        }
        if (!found) throw new IllegalArgumentException("unknown canonical issueId: " + targetIssueId);
        doc.setAnalysisIssues(rebound);
        List<AnalysisIssue> active = activeIssues(doc);
        doc.setResearchQuestions(questionFactory.create(active, doc.getSessionId(), currentIssueRevision(doc)));
        executeResearch(doc);
        Set<String> activeIds = active.stream().map(AnalysisIssue::getIssueId)
                .collect(java.util.stream.Collectors.toSet());
        doc.setIssueConclusions(previousConclusions.stream()
                .filter(conclusion -> activeIds.contains(conclusion.getIssueId()))
                .map(conclusion -> copyConclusion(conclusion, currentIssueRevision(doc)))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
        regenerateIssue(doc, targetIssueId);
        projectConclusionFields(doc.getDisputes(), doc.getIssueConclusions());
        validateCurrentRevision(doc);
    }

    /** Applies the human P04/P05 draft to canonical issues while retaining the canonical layer. */
    public void applySavedDisputes(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> saved) {
        requireCurrentCanonicalLedger(doc);
        List<CaseDisputeItem> draft = new ArrayList<>(saved == null ? List.of() : saved);
        Set<String> included = new LinkedHashSet<>();
        for (CaseDisputeItem item : draft) {
            if ("MERGE".equalsIgnoreCase(item.getCanonicalOperation())) {
                List<String> sources = item.getMergeSourceCanonicalIssueIds();
                if (sources == null || sources.size() != 2) {
                    throw new IllegalArgumentException("MERGE requires exactly two canonical source issue ids");
                }
                AnalysisIssue merged = mergeIssues(doc, sources.get(0), sources.get(1), item.getTitle());
                item.setCanonicalIssueId(merged.getIssueId());
                included.add(merged.getIssueId());
                continue;
            }
            if (!org.springframework.util.StringUtils.hasText(item.getCanonicalIssueId())) {
                List<String> elementIds = resolveElementsForFacts(doc, item.getFactIds());
                AnalysisIssue added = addUserIssue(doc, item.getTitle(), elementIds, item.getFactIds());
                item.setCanonicalIssueId(added.getIssueId());
                included.add(added.getIssueId());
                continue;
            }
            AnalysisIssue issue = requireIssue(doc, item.getCanonicalIssueId());
            if ("DISABLE".equalsIgnoreCase(item.getCanonicalOperation())) {
                issue.setStatus(AnalysisIssue.Status.INACTIVE);
                continue;
            }
            if (org.springframework.util.StringUtils.hasText(item.getTitle())) {
                issue.setTitle(questionTitle(item.getTitle()));
            }
            if (issue.getStatus() == AnalysisIssue.Status.INACTIVE) {
                issue.setStatus(AnalysisIssue.Status.ACTIVE);
            }
            included.add(issue.getIssueId());
        }
        for (AnalysisIssue issue : safe(doc.getAnalysisIssues())) {
            if ((issue.getStatus() == AnalysisIssue.Status.ACTIVE
                            || issue.getStatus() == AnalysisIssue.Status.USER_ADDED)
                    && !included.contains(issue.getIssueId())) {
                issue.setStatus(AnalysisIssue.Status.INACTIVE);
            }
        }
        Set<String> visible = activeIssues(doc).stream()
                .map(AnalysisIssue::getIssueId).collect(java.util.stream.Collectors.toSet());
        draft.removeIf(item -> item.getCanonicalIssueId() != null
                && !visible.contains(item.getCanonicalIssueId()));
        doc.setDisputes(draft);
        rebuildResearchAndConclusions(doc);
        validateCurrentRevision(doc);
    }

    public void validateCurrentRevision(CaseAnalysisSessionDocument doc) {
        String expected = currentIssueRevision(doc);
        boolean invalid = safe(doc.getAnalysisIssues()).stream().anyMatch(row -> !expected.equals(row.getRevision()))
                || safe(doc.getResearchQuestions()).stream().anyMatch(row -> !expected.equals(row.getRevision()))
                || safe(doc.getAuthorityRefs()).stream().anyMatch(row -> !expected.equals(row.getRevision()))
                || safe(doc.getIssueConclusions()).stream().anyMatch(row -> !expected.equals(row.getRevision()));
        if (invalid) throw new IllegalStateException("ISSUE_REVISION_MISMATCH: expected=" + expected);
    }

    public void validateDisplayReady(CaseAnalysisSessionDocument doc) {
        validateCurrentRevision(doc);
        String revision = currentIssueRevision(doc);
        Set<String> active = activeIssues(doc).stream()
                .filter(issue -> revision.equals(issue.getRevision()))
                .map(AnalysisIssue::getIssueId).collect(java.util.stream.Collectors.toSet());
        Set<String> concluded = safe(doc.getIssueConclusions()).stream()
                .filter(conclusion -> revision.equals(conclusion.getRevision()))
                .map(IssueConclusion::getIssueId).collect(java.util.stream.Collectors.toSet());
        boolean invalid = safe(doc.getDisputes()).stream().anyMatch(row ->
                row == null || !active.contains(row.getCanonicalIssueId())
                        || !concluded.contains(row.getCanonicalIssueId()));
        if (invalid) throw new IllegalStateException("P05_NOT_READY: visible dispute lacks current canonical backing");
    }

    /** Compatibility name retained for callers; projection is now non-destructive. */
    public void projectCanonicalDisputes(CaseAnalysisSessionDocument doc) {
        Set<String> visible = activeIssues(doc).stream()
                .map(AnalysisIssue::getIssueId).collect(java.util.stream.Collectors.toSet());
        if (doc.getDisputes() != null) {
            doc.getDisputes().removeIf(item -> item != null
                    && item.getCanonicalIssueId() != null
                    && !visible.contains(item.getCanonicalIssueId()));
        }
        projectConclusionFields(doc.getDisputes(), doc.getIssueConclusions());
    }

    private void bindIssuesToDisplay(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> displayItems) {
        List<CaseDisputeItem> items = new ArrayList<>(displayItems == null ? List.of() : displayItems);
        Set<CaseDisputeItem> used = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<String, AnalysisElement> elementById = doc.getOrganize().getElements().stream()
                .collect(java.util.stream.Collectors.toMap(
                        AnalysisElement::getElementId, e -> e, (left, right) -> left, LinkedHashMap::new));
        for (AnalysisIssue issue : activeIssues(doc)) {
            CaseDisputeItem target = items.stream()
                    .filter(item -> !used.contains(item))
                    .filter(item -> matches(issue, item, elementById))
                    .findFirst()
                    .orElseGet(() -> items.stream().filter(item -> !used.contains(item)).findFirst().orElse(null));
            if (target == null) continue;
            target.setCanonicalIssueId(issue.getIssueId());
            used.add(target);
        }
        Set<String> visible = activeIssues(doc).stream().map(AnalysisIssue::getIssueId).collect(
                java.util.stream.Collectors.toSet());
        items.removeIf(item -> item != null
                && item.getCanonicalIssueId() != null
                && !visible.contains(item.getCanonicalIssueId()));
        doc.setDisputes(items);
    }

    private static boolean matches(
            AnalysisIssue issue, CaseDisputeItem item, Map<String, AnalysisElement> elements) {
        if (issue.getIssueId().equals(item.getCanonicalIssueId())) return true;
        Set<String> codes = issue.getElementIds().stream().map(elements::get)
                .filter(java.util.Objects::nonNull).map(AnalysisElement::getElementCode)
                .collect(java.util.stream.Collectors.toSet());
        if (item.getIssueCode() != null && codes.contains(item.getIssueCode())) return true;
        if (item.getFactIds() != null && item.getFactIds().stream().anyMatch(issue.getFactIds()::contains)) return true;
        String title = item.getTitle() == null ? "" : item.getTitle().replaceAll("[是否？?\\s]", "");
        return elements.values().stream()
                .filter(e -> issue.getElementIds().contains(e.getElementId()))
                .map(AnalysisElement::getName).filter(java.util.Objects::nonNull)
                .map(name -> name.replaceAll("[是否？?\\s]", ""))
                .anyMatch(name -> !name.isBlank() && (title.contains(name) || name.contains(title)));
    }

    private static void projectConclusionFields(
            List<CaseDisputeItem> items, List<IssueConclusion> conclusions) {
        Map<String, IssueConclusion> byIssue = safe(conclusions).stream()
                .collect(java.util.stream.Collectors.toMap(
                        IssueConclusion::getIssueId, c -> c, (left, right) -> right, LinkedHashMap::new));
        for (CaseDisputeItem item : safe(items)) {
            IssueConclusion conclusion = byIssue.get(item.getCanonicalIssueId());
            if (conclusion == null) continue;
            item.setConclusionType(conclusion.getConclusionType().name());
            item.setConclusionConditions(new ArrayList<>(conclusion.getConditions()));
            item.setConclusionNextActions(new ArrayList<>(conclusion.getNextActions()));
            item.setPartyArguments(new LinkedHashMap<>(conclusion.getPartyArguments()));
            item.setCounterAuthorityRefs(new ArrayList<>(conclusion.getCounterAuthorityRefs()));
        }
    }

    private static List<AnalysisIssue> activeIssues(CaseAnalysisSessionDocument doc) {
        return safe(doc.getAnalysisIssues()).stream()
                .filter(issue -> issue.getStatus() == AnalysisIssue.Status.ACTIVE
                        || issue.getStatus() == AnalysisIssue.Status.USER_ADDED)
                .toList();
    }

    private static List<AnalysisIssue> topologicalIssues(List<AnalysisIssue> issues) {
        Map<String, AnalysisIssue> byId = issues.stream().collect(java.util.stream.Collectors.toMap(
                AnalysisIssue::getIssueId, issue -> issue, (left, right) -> left, LinkedHashMap::new));
        Map<String, Integer> indegree = new LinkedHashMap<>();
        Map<String, List<String>> dependents = new LinkedHashMap<>();
        for (AnalysisIssue issue : issues) {
            int count = 0;
            for (String dependency : issue.getDependsOnIssueIds()) {
                if (!byId.containsKey(dependency)) continue;
                count++;
                dependents.computeIfAbsent(dependency, ignored -> new ArrayList<>()).add(issue.getIssueId());
            }
            indegree.put(issue.getIssueId(), count);
        }
        java.util.ArrayDeque<String> ready = new java.util.ArrayDeque<>();
        indegree.forEach((id, count) -> {
            if (count == 0) ready.add(id);
        });
        List<AnalysisIssue> ordered = new ArrayList<>();
        while (!ready.isEmpty()) {
            String id = ready.removeFirst();
            ordered.add(byId.get(id));
            for (String dependent : dependents.getOrDefault(id, List.of())) {
                int next = indegree.computeIfPresent(dependent, (ignored, count) -> count - 1);
                if (next == 0) ready.addLast(dependent);
            }
        }
        if (ordered.size() != issues.size()) {
            throw new IllegalStateException("ISSUE_DEPENDENCY_CYCLE");
        }
        return ordered;
    }

    private static Set<String> descendantIds(
            List<AnalysisIssue> issues, Set<String> sourceIds) {
        LinkedHashSet<String> descendants = new LinkedHashSet<>();
        boolean changed;
        do {
            changed = false;
            for (AnalysisIssue issue : issues) {
                if (issue == null || sourceIds.contains(issue.getIssueId())
                        || descendants.contains(issue.getIssueId())) {
                    continue;
                }
                boolean reachable = safe(issue.getDependsOnIssueIds()).stream()
                        .anyMatch(id -> sourceIds.contains(id) || descendants.contains(id));
                if (reachable) changed = descendants.add(issue.getIssueId()) || changed;
            }
        } while (changed);
        return descendants;
    }

    private static void replaceQuestion(List<ResearchQuestion> questions, ResearchQuestion replacement) {
        for (int i = 0; i < questions.size(); i++) {
            if (java.util.Objects.equals(questions.get(i).getRqId(), replacement.getRqId())) {
                questions.set(i, replacement);
                return;
            }
        }
    }

    private static IssueConclusionCompiler.NarrativeDraft narrativeDraft(
            CaseDisputeItem item, IssueConclusion.ConclusionType deterministicType) {
        List<String> authorityIds = union(item.getAuthorityRefs(), item.getCounterAuthorityRefs());
        Map<String, String> arguments = new LinkedHashMap<>(
                item.getPartyArguments() == null ? Map.of() : item.getPartyArguments());
        List<String> parsedConditions = new ArrayList<>();
        List<String> parsedActions = new ArrayList<>();
        parseElaboration(item.getElaboration(), arguments, parsedConditions, parsedActions);
        if (arguments.isEmpty()) {
            arguments.put("CLAIMANT", item.getElaboration() == null || item.getElaboration().isBlank()
                    ? "主张方尚未提供独立论据。" : item.getElaboration());
            arguments.put("RESPONDENT", item.getOpenConditions() == null || item.getOpenConditions().isEmpty()
                    ? "相对方可围绕未证明要件提出抗辩。"
                    : String.join("；", item.getOpenConditions()));
        }
        List<String> conditions = union(union(item.getConclusionConditions(), item.getOpenConditions()), parsedConditions);
        List<String> actions = new ArrayList<>(
                item.getConclusionNextActions() == null ? List.of() : item.getConclusionNextActions());
        actions.addAll(parsedActions);
        if (actions.isEmpty() && item.getOpenConditions() != null) {
            actions.addAll(item.getOpenConditions().stream().map(value -> "核实：" + value).toList());
        }
        return new IssueConclusionCompiler.NarrativeDraft(
                deterministicType, item.getElaboration(), authorityIds, arguments, conditions, actions);
    }

    private static void parseElaboration(
            String elaboration,
            Map<String, String> arguments,
            List<String> conditions,
            List<String> actions) {
        if (!org.springframework.util.StringUtils.hasText(elaboration)) return;
        for (String segment : elaboration.split("[；;\\n]")) {
            String value = segment.trim();
            if (value.startsWith("原告：") || value.startsWith("主张方：")) {
                arguments.put("CLAIMANT", value.substring(value.indexOf('：') + 1).trim());
            } else if (value.startsWith("被告：") || value.startsWith("相对方：")) {
                arguments.put("RESPONDENT", value.substring(value.indexOf('：') + 1).trim());
            } else if (value.startsWith("条件：")) {
                conditions.add(value.substring(3).trim());
            } else if (value.startsWith("下一步：")) {
                actions.add(value.substring(4).trim());
            }
        }
    }

    private static String primaryQuery(CaseAnalysisSessionDocument doc, String issueId) {
        return safe(doc.getResearchQuestions()).stream()
                .filter(q -> q.getIssueIds().contains(issueId) && q.getType() == ResearchQuestion.Type.PRIMARY)
                .map(ResearchQuestion::getQuery).findFirst().orElse("");
    }

    private static String counterQuery(CaseAnalysisSessionDocument doc, String issueId) {
        return safe(doc.getResearchQuestions()).stream()
                .filter(q -> q.getIssueIds().contains(issueId) && q.getType() == ResearchQuestion.Type.COUNTER)
                .map(ResearchQuestion::getQuery).findFirst().orElse("");
    }

    private static void requireCurrentCanonicalLedger(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getOrganize() == null) {
            throw new IllegalStateException("P04_NOT_READY: canonical organize ledger missing");
        }
        String factRevision = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        if (!factRevision.equals(doc.getOrganize().getLedgerFactRevision())) {
            throw new IllegalStateException("P04_NOT_READY: canonical ledger stale for factRevision=" + factRevision);
        }
        if (doc.getOrganize().getElements() == null || doc.getOrganize().getElements().isEmpty()) {
            throw new IllegalStateException("P04_NOT_READY: canonical elements missing");
        }
    }

    private void rebuildResearchAndConclusions(CaseAnalysisSessionDocument doc) {
        String revision = currentIssueRevision(doc);
        List<AnalysisIssue> active = safe(doc.getAnalysisIssues()).stream()
                .filter(i -> i.getStatus() == AnalysisIssue.Status.ACTIVE
                        || i.getStatus() == AnalysisIssue.Status.USER_ADDED)
                .toList();
        List<ResearchQuestion> questions = questionFactory.create(active, doc.getSessionId(), revision);
        doc.setResearchQuestions(questions);
        executeResearch(doc);
        compileP05(doc, doc.getDisputes());
    }

    private static AnalysisIssue requireIssue(CaseAnalysisSessionDocument doc, String issueId) {
        requireCurrentCanonicalLedger(doc);
        return safe(doc.getAnalysisIssues()).stream()
                .filter(issue -> issueId != null && issueId.equals(issue.getIssueId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown canonical issueId: " + issueId));
    }

    private static AnalysisIssue copyIssue(AnalysisIssue source) {
        AnalysisIssue copy = new AnalysisIssue();
        copy.setIssueId(source.getIssueId());
        copy.setTitle(source.getTitle());
        copy.setDomain(source.getDomain());
        copy.setScenarioCode(source.getScenarioCode());
        copy.setElementCodes(new ArrayList<>(source.getElementCodes()));
        copy.setRole(source.getRole());
        copy.setDecisionImpact(source.getDecisionImpact());
        copy.setElementIds(new ArrayList<>(source.getElementIds()));
        copy.setDependsOnIssueIds(new ArrayList<>(source.getDependsOnIssueIds()));
        copy.setFactIds(new ArrayList<>(source.getFactIds()));
        copy.setStatus(source.getStatus());
        copy.setSessionId(source.getSessionId());
        copy.setRevision(source.getRevision());
        copy.setCreatedAt(Instant.now());
        copy.setSourceRefs(new ArrayList<>(source.getSourceRefs()));
        return copy;
    }

    private static AnalysisIssue templateIssue(CaseAnalysisSessionDocument doc, CaseDisputeItem row) {
        AnalysisIssue issue = new AnalysisIssue();
        String title = org.springframework.util.StringUtils.hasText(row.getTitle())
                ? row.getTitle().trim() : "人工补充争点？";
        issue.setIssueId(stableUserIssueId(
                doc.getSessionId(), currentIssueRevision(doc), title, List.of(String.valueOf(row.getId()))));
        issue.setTitle(title.endsWith("？") || title.endsWith("?") ? title : title + "？");
        issue.setDomain(doc.getOrganize().getScenarioType());
        issue.setScenarioCode(row.getIssueCode());
        issue.setElementCodes(row.getIssueCode() == null ? List.of() : List.of(row.getIssueCode()));
        issue.setRole("PROCEDURE".equalsIgnoreCase(row.getDisputeType())
                ? AnalysisIssue.Role.PROCEDURAL : AnalysisIssue.Role.SECONDARY);
        issue.setDecisionImpact(AnalysisIssue.DecisionImpact.MEDIUM);
        issue.setElementIds(new ArrayList<>());
        issue.setFactIds(new ArrayList<>(row.getFactIds() == null ? List.of() : row.getFactIds()));
        issue.setStatus(AnalysisIssue.Status.USER_ADDED);
        issue.setSessionId(doc.getSessionId());
        issue.setRevision(currentIssueRevision(doc));
        issue.setCreatedAt(Instant.now());
        return issue;
    }

    private static IssueConclusion copyConclusion(IssueConclusion source, String revision) {
        IssueConclusion copy = new IssueConclusion();
        copy.setIssueId(source.getIssueId());
        copy.setSupportingElementIds(new ArrayList<>(source.getSupportingElementIds()));
        copy.setAdverseElementIds(new ArrayList<>(source.getAdverseElementIds()));
        copy.setUnknownElementIds(new ArrayList<>(source.getUnknownElementIds()));
        copy.setAuthorityRefs(new ArrayList<>(source.getAuthorityRefs()));
        copy.setCounterAuthorityRefs(new ArrayList<>(source.getCounterAuthorityRefs()));
        copy.setPartyArguments(new LinkedHashMap<>(source.getPartyArguments()));
        copy.setEstablishedFactIds(new ArrayList<>(source.getEstablishedFactIds()));
        copy.setUnprovenElementIds(new ArrayList<>(source.getUnprovenElementIds()));
        copy.setEvidenceGapIds(new ArrayList<>(source.getEvidenceGapIds()));
        copy.setNextActions(new ArrayList<>(source.getNextActions()));
        copy.setConclusionType(source.getConclusionType());
        copy.setConclusion(source.getConclusion());
        copy.setConditions(new ArrayList<>(source.getConditions()));
        copy.setSessionId(source.getSessionId());
        copy.setRevision(revision);
        copy.setCreatedAt(Instant.now());
        copy.setSourceRefs(new ArrayList<>(source.getSourceRefs()));
        return copy;
    }

    private static Set<String> canonicalFactIds(List<AnalysisElement> elements) {
        Set<String> ids = new LinkedHashSet<>();
        for (AnalysisElement element : elements) {
            ids.addAll(element.getSupportingFactIds());
            ids.addAll(element.getAdverseFactIds());
            ids.addAll(element.getContestedFactIds());
        }
        return ids;
    }

    private static List<String> resolveElementsForFacts(
            CaseAnalysisSessionDocument doc, List<String> factIds) {
        Set<String> facts = new LinkedHashSet<>(factIds == null ? List.of() : factIds);
        List<String> elements = doc.getOrganize().getElements().stream()
                .filter(element -> union(
                                union(element.getSupportingFactIds(), element.getAdverseFactIds()),
                                element.getContestedFactIds())
                        .stream().anyMatch(facts::contains))
                .map(AnalysisElement::getElementId)
                .toList();
        return elements;
    }

    private static List<String> union(List<String> left, List<String> right) {
        LinkedHashSet<String> values = new LinkedHashSet<>(left == null ? List.of() : left);
        values.addAll(right == null ? List.of() : right);
        return new ArrayList<>(values);
    }

    private static String currentIssueRevision(CaseAnalysisSessionDocument doc) {
        return String.valueOf(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
    }

    private static String stableUserIssueId(
            String sessionId, String revision, String title, List<String> sources) {
        String seed = sessionId + "|" + revision + "|USER_ISSUE|" + title + "|" + String.join(",", sources);
        return "AI-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static String questionTitle(String title) {
        String value = title == null ? "人工补充争点" : title.trim().replaceAll("[？?]+$", "");
        return value + "？";
    }

    private static AnalysisIssue.Role mergedRole(AnalysisIssue.Role left, AnalysisIssue.Role right) {
        if (left == right) return left;
        if (left == AnalysisIssue.Role.PROCEDURAL || right == AnalysisIssue.Role.PROCEDURAL) {
            return AnalysisIssue.Role.PROCEDURAL;
        }
        if (left == AnalysisIssue.Role.DEFENSIVE || right == AnalysisIssue.Role.DEFENSIVE) {
            return AnalysisIssue.Role.DEFENSIVE;
        }
        if (left == AnalysisIssue.Role.CALCULATION || right == AnalysisIssue.Role.CALCULATION) {
            return AnalysisIssue.Role.CALCULATION;
        }
        return AnalysisIssue.Role.CORE;
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }
}
