package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ProofStrength;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Builds one deterministic evidence row per canonical proposition. */
@Component
public class EvidenceMatrixProjector {

    public List<EvidenceMatrixRow> project(IssueConclusionProjectionContext context) {
        Map<String, String> evidenceIds = evidenceIds(context);
        Map<String, List<AnalysisElement>> elementsByProposition = elementsByProposition(context.getElements());
        List<EvidenceMatrixRow> rows = new ArrayList<>();
        for (AnalysisProposition proposition : context.getPropositions()) {
            List<String> supporting = canonicalEvidence(
                    firstNonEmpty(proposition.getEvidenceIds(), proposition.getSupportingFactIds()), evidenceIds);
            List<String> adverse = canonicalEvidence(proposition.getAdverseFactIds(), evidenceIds);
            ProofStrength strength = canonicalStrength(proposition);
            List<AnalysisElement> elements =
                    elementsByProposition.getOrDefault(proposition.getPropositionId(), List.of());

            EvidenceMatrixRow row = new EvidenceMatrixRow();
            row.setRowId(context.getSessionId() + ":" + context.getIssueRevision()
                    + ":evidence:" + proposition.getPropositionId());
            row.setPropositionId(proposition.getPropositionId());
            row.setBurdenParty(proposition.getBurdenParty());
            row.setEvidenceIds(supporting);
            row.setAdverseEvidenceIds(adverse);
            row.setProofStrength(strength);
            row.setRisk(risk(strength, adverse));
            row.setGap(gap(strength, supporting, elements));
            row.setAction(action(strength, elements));
            row.setElementIds(elements.stream().map(AnalysisElement::getElementId).toList());
            row.setPriority(priority(elements));
            row.setSessionId(context.getSessionId());
            row.setRevision(context.getIssueRevision());
            row.setCreatedAt(proposition.getCreatedAt());
            row.setSourceRefs(matrixSourceRefs(proposition, elements));
            populateEvidenceCatalog(row, context.getEvidence());
            rows.add(row);
        }
        return List.copyOf(rows);
    }

    private static List<SourceRef> matrixSourceRefs(
            AnalysisProposition proposition, List<AnalysisElement> elements) {
        Map<String, SourceRef> refs = new LinkedHashMap<>();
        addMatrixRefs(refs, proposition.getSourceRefs());
        for (AnalysisElement element : elements) addMatrixRefs(refs, element.getSourceRefs());
        return IssueConclusionProjectionContext.safeRefs(new ArrayList<>(refs.values()));
    }

    private static void addMatrixRefs(Map<String, SourceRef> out, List<SourceRef> refs) {
        if (refs == null) return;
        for (SourceRef ref : refs) {
            if (ref == null) continue;
            String key = String.valueOf(ref.refId()) + "|" + ref.factId() + "|" + ref.attachmentId()
                    + "|" + ref.pageFrom() + "|" + ref.pageTo();
            out.putIfAbsent(key, ref);
        }
    }

    private static void populateEvidenceCatalog(EvidenceMatrixRow row, List<EvidenceRef> evidence) {
        Set<String> rowIds = new LinkedHashSet<>(row.getEvidenceIds());
        rowIds.addAll(row.getAdverseEvidenceIds());
        Map<String, String> locators = new LinkedHashMap<>();
        Map<String, String> displayNames = new LinkedHashMap<>();
        for (EvidenceRef ref : evidence) {
            if (ref == null || !rowIds.contains(ref.getEvidenceId())) continue;
            locators.put(ref.getEvidenceId(), ref.getLocator() == null ? "" : ref.getLocator());
            displayNames.put(ref.getEvidenceId(),
                    StringUtils.hasText(ref.getDisplayName()) ? ref.getDisplayName() : ref.getEvidenceId());
        }
        row.setEvidenceLocators(locators);
        row.setEvidenceDisplayNames(displayNames);
    }

    private static ProofStrength canonicalStrength(AnalysisProposition proposition) {
        if (proposition.getCurrentProofStrength() != null) return proposition.getCurrentProofStrength();
        SupportStatus status = proposition.getStatus();
        if (status == null) return ProofStrength.NONE;
        return switch (status) {
            case SUPPORTED -> ProofStrength.STRONG;
            case PARTIALLY_SUPPORTED -> ProofStrength.MEDIUM;
            case CONTESTED -> ProofStrength.CONTESTED;
            case UNSUPPORTED, NOT_APPLICABLE, UNKNOWN -> ProofStrength.NONE;
        };
    }

    private static String risk(ProofStrength strength, List<String> adverse) {
        if (!adverse.isEmpty() || strength == ProofStrength.CONTESTED) return "存在相反证据，命题证明状态有争议";
        return switch (strength) {
            case NONE -> "当前无证据支持该命题";
            case WEAK -> "现有证据证明力较弱";
            case MEDIUM -> "现有证据仍需交叉核验";
            case STRONG -> "未识别结构化重大证据风险";
            case CONTESTED -> "命题证明状态有争议";
        };
    }

    private static String gap(
            ProofStrength strength, List<String> supporting, List<AnalysisElement> elements) {
        if (elements.isEmpty()) return "无关联要件：需先修复 proposition-element 关联";
        Set<String> questions = new LinkedHashSet<>();
        for (AnalysisElement element : elements) {
            if (element != null && element.getMissingFactQuestions() != null) {
                questions.addAll(element.getMissingFactQuestions());
            }
        }
        if (!questions.isEmpty()) return String.join("；", questions);
        if (supporting.isEmpty()) return "缺少支持该命题的可引用证据";
        if (strength == ProofStrength.WEAK || strength == ProofStrength.CONTESTED) {
            return "需补强或核验现有证据";
        }
        return "";
    }

    private static String action(ProofStrength strength, List<AnalysisElement> elements) {
        if (elements.isEmpty()) return "修复命题与要件关联后再制定补证动作";
        List<String> elementIds = elements.stream().map(AnalysisElement::getElementId).toList();
        boolean hasQuestions = elements.stream().anyMatch(element ->
                element != null && element.getMissingFactQuestions() != null
                        && !element.getMissingFactQuestions().isEmpty());
        if (hasQuestions) {
            return "围绕关联要件补证：" + String.join(",", elementIds);
        }
        return switch (strength) {
            case NONE -> "收集能够直接证明该命题的材料";
            case WEAK -> "补充独立证据并核验真实性";
            case CONTESTED -> "核验相反证据并形成质证方案";
            case MEDIUM -> "核验证据链完整性";
            case STRONG -> "保存原件并准备举证说明";
        };
    }

    private static String priority(List<AnalysisElement> elements) {
        return elements.stream()
                .map(AnalysisElement::getImportance)
                .filter(java.util.Objects::nonNull)
                .min(java.util.Comparator.comparingInt(Enum::ordinal))
                .map(Enum::name)
                .orElse("CRITICAL");
    }

    private static Map<String, String> evidenceIds(IssueConclusionProjectionContext context) {
        Map<String, String> out = new LinkedHashMap<>();
        for (EvidenceRef ref : context.getEvidence()) {
            if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) continue;
            out.put(ref.getEvidenceId(), ref.getEvidenceId());
            if (StringUtils.hasText(ref.getFactId())) out.put(ref.getFactId(), ref.getEvidenceId());
            if (StringUtils.hasText(ref.getAttachmentId())) out.put(ref.getAttachmentId(), ref.getEvidenceId());
            if (StringUtils.hasText(ref.getRetrievalHitId())) out.put(ref.getRetrievalHitId(), ref.getEvidenceId());
        }
        context.getPropositions().forEach(row -> addSourceRefs(out, row.getSourceRefs()));
        context.getElements().forEach(row -> addSourceRefs(out, row.getSourceRefs()));
        return out;
    }

    private static void addSourceRefs(Map<String, String> out, List<SourceRef> refs) {
        if (refs == null) return;
        for (SourceRef ref : refs) {
            if (ref == null) continue;
            String canonical = StringUtils.hasText(ref.refId()) ? ref.refId()
                    : (StringUtils.hasText(ref.factId()) ? ref.factId() : ref.attachmentId());
            if (!StringUtils.hasText(canonical)) continue;
            for (String id : new String[] {ref.refId(), ref.factId(), ref.attachmentId()}) {
                if (StringUtils.hasText(id)) out.putIfAbsent(id, canonical);
            }
        }
    }

    private static List<String> canonicalEvidence(List<String> ids, Map<String, String> evidenceIds) {
        Set<String> out = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                String canonical = evidenceIds.get(id);
                if (StringUtils.hasText(canonical)) out.add(canonical);
            }
        }
        return List.copyOf(out);
    }

    private static List<String> firstNonEmpty(List<String> first, List<String> second) {
        return first != null && !first.isEmpty() ? first : second;
    }

    private static Map<String, List<AnalysisElement>> elementsByProposition(List<AnalysisElement> elements) {
        Map<String, List<AnalysisElement>> out = new LinkedHashMap<>();
        for (AnalysisElement element : elements == null ? List.<AnalysisElement>of() : elements) {
            if (element == null || element.getPropositionIds() == null) continue;
            for (String propositionId : element.getPropositionIds()) {
                out.computeIfAbsent(propositionId, ignored -> new ArrayList<>()).add(element);
            }
        }
        return out;
    }
}
