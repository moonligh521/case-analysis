package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class ProvenanceValidator implements P11Validator {
    @Override
    public String name() {
        return "provenance";
    }

    @Override
    public List<P11QualityIssue> validate(P11ValidationContext context) {
        List<P11QualityIssue> out = new ArrayList<>();
        Set<String> certainIssues = context.issueConclusions().stream()
                .filter(P11ValidationSupport::certain)
                .map(c -> c.getIssueId()).collect(java.util.stream.Collectors.toSet());
        Set<String> assertedFacts = context.issueConclusions().stream()
                .filter(P11ValidationSupport::certain)
                .flatMap(c -> P11ValidationSupport.safe(c.getEstablishedFactIds()).stream())
                .collect(java.util.stream.Collectors.toSet());
        Set<String> assertedElements = context.issueConclusions().stream()
                .filter(P11ValidationSupport::certain)
                .flatMap(c -> java.util.stream.Stream.concat(
                        P11ValidationSupport.safe(c.getSupportingElementIds()).stream(),
                        P11ValidationSupport.safe(c.getAdverseElementIds()).stream()))
                .collect(java.util.stream.Collectors.toSet());
        Set<String> assertedPropositions = context.elements().stream()
                .filter(e -> e != null && assertedElements.contains(e.getElementId()))
                .flatMap(e -> P11ValidationSupport.safe(e.getPropositionIds()).stream())
                .collect(java.util.stream.Collectors.toSet());
        context.canonicalFacts().forEach(f -> {
            if (f != null && assertedFacts.contains(f.getCaseFactId())
                    && (!context.factRevision().equals(f.getFactRevision())
                            || !P11SourceRefPolicy.hasValid(f.getSourceRefs(), context))) {
                missing(out, f.getCaseFactId(), P11ValidationSupport.FACT_REPAIR);
            }
        });
        context.propositions().forEach(p -> {
            if (p != null && assertedPropositions.contains(p.getPropositionId())
                    && (!context.factRevision().equals(p.getRevision())
                            || !P11SourceRefPolicy.hasValid(p.getSourceRefs(), context))) {
                missing(out, p.getPropositionId(), P11ValidationSupport.FACT_REPAIR);
            }
        });
        context.elements().forEach(e -> {
            if (e != null && assertedElements.contains(e.getElementId())
                    && (!context.factRevision().equals(e.getRevision())
                            || !P11SourceRefPolicy.hasValid(e.getSourceRefs(), context))) {
                missing(out, e.getElementId(), P11ValidationSupport.FACT_REPAIR);
            } else if (e != null && P11ValidationSupport.unsupported(e)) {
                out.add(new P11QualityIssue(
                        "P11_UNPROVEN_ELEMENT", P11IssueSeverity.WARNING, List.of(e.getElementId()),
                        "未证明要件保留为 gap，不得确定化", P11ValidationSupport.FACT_REPAIR));
            }
        });
        context.issues().forEach(i -> {
            if (i != null && certainIssues.contains(i.getIssueId())
                    && !P11SourceRefPolicy.hasValid(i.getSourceRefs(), context)) {
                missing(out, i.getIssueId(), P11ValidationSupport.ISSUE_REPAIR);
            }
        });
        context.issueConclusions().forEach(c -> {
            if (P11ValidationSupport.certain(c)
                    && !P11SourceRefPolicy.hasValid(c.getSourceRefs(), context)) {
                missing(out, c.getIssueId(), P11ValidationSupport.ISSUE_REPAIR);
            }
        });

        Set<String> referencedAuthorities = referencedAuthorities(context);
        Map<String, AuthorityRef> authorities = context.allAuthorityRefs().stream()
                .filter(java.util.Objects::nonNull)
                .filter(a -> StringUtils.hasText(a.getRetrievalHitId()))
                .collect(java.util.stream.Collectors.toMap(
                        AuthorityRef::getRetrievalHitId, a -> a, (left, right) -> left));
        Map<String, ResearchQuestion> questions = context.researchQuestions().stream()
                .filter(java.util.Objects::nonNull)
                .filter(q -> StringUtils.hasText(q.getRqId()))
                .collect(java.util.stream.Collectors.toMap(
                        ResearchQuestion::getRqId, q -> q, (left, right) -> left));
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (conclusion == null) continue;
            for (String id : java.util.stream.Stream.concat(
                            P11ValidationSupport.safe(conclusion.getAuthorityRefs()).stream(),
                            P11ValidationSupport.safe(conclusion.getCounterAuthorityRefs()).stream())
                    .distinct().toList()) {
                boolean topologyValid = context.allAuthorityRefs().stream()
                        .filter(java.util.Objects::nonNull)
                        .filter(authority -> id.equals(authority.getRetrievalHitId()))
                        .anyMatch(authority -> {
                            ResearchQuestion question = questions.get(authority.getRqId());
                            return authority.getIssueIds() != null
                                    && !authority.getIssueIds().isEmpty()
                                    && authority.getIssueIds().contains(conclusion.getIssueId())
                                    && question != null
                                    && question.getIssueIds() != null
                                    && question.getIssueIds().contains(conclusion.getIssueId())
                                    && context.issueRevision().equals(authority.getRevision());
                        });
                if (!topologyValid) {
                    out.add(blocker(
                            "P11_AUTHORITY_TOPOLOGY_INVALID",
                            List.of(id),
                            "结论法源未通过当前 issue→RQ→authority revision 拓扑",
                            P11ValidationSupport.AUTHORITY_REPAIR));
                }
            }
        }
        for (String id : referencedAuthorities) {
            AuthorityRef authority = authorities.get(id);
            if (authority == null || authority.getValidationStatus() != AuthorityRef.ValidationStatus.VERIFIED) {
                out.add(blocker("P11_AUTHORITY_NOT_VERIFIED", List.of(id),
                        "实际引用法源不是 VERIFIED", P11ValidationSupport.AUTHORITY_REPAIR));
            }
            if (authority != null
                    && authority.getPropositionSupport() == AuthorityRef.PropositionSupport.UNSUPPORTED) {
                out.add(blocker("P11_AUTHORITY_DOES_NOT_SUPPORT", List.of(id),
                        "实际引用法源不支持当前确定结论", P11ValidationSupport.AUTHORITY_REPAIR));
            }
            if (authority != null && (!context.issueRevision().equals(authority.getRevision())
                    || context.session() == null
                    || !context.session().getSessionId().equals(authority.getSessionId()))) {
                out.add(blocker("P11_AUTHORITY_STALE", List.of(id),
                        "实际引用法源不属于当前 revision", P11ValidationSupport.AUTHORITY_REPAIR));
            }
            if (authority == null || !StringUtils.hasText(authority.getTextAnchor())
                    || !StringUtils.hasText(authority.getArticleOrCaseNo())
                    || !P11SourceRefPolicy.hasValid(authority.getSourceRefs(), context)) {
                out.add(blocker("P11_AUTHORITY_ANCHOR_MISSING", List.of(id),
                        "实际引用法源缺少精确锚点", P11ValidationSupport.AUTHORITY_REPAIR));
            }
        }

        Set<String> canonical = P11ValidationSupport.canonicalIds(context);
        Set<String> allowedSources = allowedSources(context, referencedAuthorities);
        for (var block : P11ValidationSupport.resultBlocks(context.resultProjection())) {
            for (String id : block.sourceIds()) {
                if (!allowedSources.contains(id)) {
                    out.add(blocker("P11_NEW_RESULT_SOURCE_ID", List.of(id),
                            block.name() + " 引入上游不存在的来源", resultRepair(block.name())));
                }
            }
            for (Map<String, Object> row : block.statements()) {
                if (row == null) continue;
                List<String> rowIds = strings(row.get("canonicalIds"));
                List<SourceRef> refs = sourceRefs(row.get("sourceRefs"));
                String owner = row.get("issueId") == null
                        ? String.valueOf(row.getOrDefault("rowId", block.name()))
                        : String.valueOf(row.get("issueId"));
                if (rowIds.isEmpty() || refs.isEmpty() || (!P11SourceRefPolicy.hasValid(refs, context)
                        && !canonicalProvenance(rowIds, context))) {
                    out.add(blocker("P11_RESULT_STATEMENT_SOURCE_MISSING",
                            List.of(block.name(), owner), "成果逐项缺少 canonicalIds/sourceRefs",
                            resultRepair(block.name())));
                }
                for (String id : rowIds) {
                    if (!canonical.contains(id)) {
                        out.add(blocker("P11_DANGLING_CANONICAL_REF", List.of(id),
                                "成果逐项 canonicalId 无法解析", resultRepair(block.name())));
                    }
                }
            }
        }

        Set<String> resolvable = new LinkedHashSet<>(allowedSources);
        context.canonicalFacts().forEach(f -> P11ValidationSupport.add(
                resolvable, f == null ? null : f.getCaseFactId()));
        context.propositions().forEach(p -> {
            if (p == null || !assertedPropositions.contains(p.getPropositionId())) return;
            unresolved(out, p.getEvidenceIds(), resolvable);
            unresolved(out, p.getSupportingFactIds(), resolvable);
            unresolved(out, p.getAdverseFactIds(), resolvable);
        });
        context.elements().forEach(e -> {
            if (e == null || !assertedElements.contains(e.getElementId())) return;
            unresolved(out, e.getEvidenceIds(), resolvable);
            unresolved(out, e.getSupportingFactIds(), resolvable);
            unresolved(out, e.getAdverseFactIds(), resolvable);
        });
        return out.stream().distinct().toList();
    }

    private static Set<String> referencedAuthorities(P11ValidationContext context) {
        Set<String> ids = new LinkedHashSet<>();
        context.issueConclusions().forEach(c -> {
            if (c != null) {
                ids.addAll(P11ValidationSupport.safe(c.getAuthorityRefs()));
                ids.addAll(P11ValidationSupport.safe(c.getCounterAuthorityRefs()));
            }
        });
        P11ValidationSupport.resultBlocks(context.resultProjection()).forEach(block -> {
            ids.addAll(block.sourceIds());
            block.statements().forEach(row -> {
                if (row != null && row.get("retrievalHitId") != null) {
                    ids.add(String.valueOf(row.get("retrievalHitId")));
                }
            });
        });
        Set<String> known = context.allAuthorityRefs().stream()
                .filter(java.util.Objects::nonNull).map(AuthorityRef::getRetrievalHitId)
                .collect(java.util.stream.Collectors.toSet());
        ids.retainAll(known);
        context.issueConclusions().forEach(c -> {
            if (c != null) {
                ids.addAll(P11ValidationSupport.safe(c.getAuthorityRefs()));
                ids.addAll(P11ValidationSupport.safe(c.getCounterAuthorityRefs()));
            }
        });
        return ids;
    }

    private static Set<String> allowedSources(P11ValidationContext context, Set<String> authorities) {
        Set<String> ids = new LinkedHashSet<>(authorities);
        context.evidence().forEach(e -> {
            if (e != null) {
                P11ValidationSupport.add(ids, e.getEvidenceId());
                P11ValidationSupport.add(ids, e.getFactId());
                P11ValidationSupport.add(ids, e.getAttachmentId());
                P11ValidationSupport.add(ids, e.getRetrievalHitId());
            }
        });
        context.canonicalFacts().forEach(f -> addRefs(ids, f == null ? null : f.getSourceRefs()));
        context.propositions().forEach(p -> addRefs(ids, p == null ? null : p.getSourceRefs()));
        context.elements().forEach(e -> addRefs(ids, e == null ? null : e.getSourceRefs()));
        return ids;
    }

    private static void addRefs(Set<String> ids, List<SourceRef> refs) {
        P11ValidationSupport.safe(refs).forEach(ref -> {
            if (ref != null) {
                P11ValidationSupport.add(ids, ref.refId());
                P11ValidationSupport.add(ids, ref.factId());
            }
        });
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof Collection<?> values)) return List.of();
        return values.stream().filter(java.util.Objects::nonNull).map(String::valueOf).toList();
    }

    private static List<SourceRef> sourceRefs(Object value) {
        if (!(value instanceof Collection<?> values)) return List.of();
        List<SourceRef> out = new ArrayList<>();
        for (Object item : values) {
            if (item instanceof SourceRef ref) {
                out.add(ref);
            } else if (item instanceof Map<?, ?> map) {
                SourceRef coerced = coerceSourceRef(map);
                if (coerced != null) {
                    out.add(coerced);
                }
            }
        }
        return out;
    }

    /** JSON 往返后 sourceRefs 常变成 Map；不强制 SourceRef 类型会误判 SOURCE_MISSING。 */
    private static SourceRef coerceSourceRef(Map<?, ?> map) {
        if (map == null || map.isEmpty()) {
            return null;
        }
        SourceRefType type = null;
        Object rawType = map.get("type");
        if (rawType instanceof SourceRefType typed) {
            type = typed;
        } else if (rawType != null) {
            try {
                type = SourceRefType.valueOf(String.valueOf(rawType));
            } catch (IllegalArgumentException ignored) {
                type = null;
            }
        }
        Integer pageFrom = asInt(map.get("pageFrom"));
        if (pageFrom == null) {
            pageFrom = asInt(map.get("pageNo"));
        }
        Integer pageTo = asInt(map.get("pageTo"));
        if (pageTo == null) {
            pageTo = pageFrom;
        }
        return new SourceRef(
                asText(map.get("attachmentId")),
                asText(map.get("fileName")),
                pageFrom,
                pageTo,
                asText(map.get("factId")),
                asText(map.get("quote")),
                asText(map.get("confidence")),
                type,
                asText(map.get("refId")));
    }

    private static String asText(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() || "null".equalsIgnoreCase(text) ? null : text;
    }

    private static Integer asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean canonicalProvenance(List<String> ids, P11ValidationContext context) {
        for (String id : ids) {
            boolean valid = context.canonicalFacts().stream()
                    .anyMatch(f -> f != null && id.equals(f.getCaseFactId())
                            && P11SourceRefPolicy.hasValid(f.getSourceRefs(), context));
            if (valid) return true;
            valid = context.propositions().stream()
                    .anyMatch(p -> p != null && id.equals(p.getPropositionId())
                            && P11SourceRefPolicy.hasValid(p.getSourceRefs(), context));
            if (valid) return true;
            valid = context.elements().stream()
                    .anyMatch(e -> e != null && id.equals(e.getElementId())
                            && P11SourceRefPolicy.hasValid(e.getSourceRefs(), context));
            if (valid) return true;
        }
        return false;
    }

    private static void missing(List<P11QualityIssue> out, String id, String repair) {
        out.add(blocker("P11_SOURCE_REF_MISSING", List.of(String.valueOf(id)),
                "canonical 实体缺少当前精确来源", repair));
    }

    private static void unresolved(List<P11QualityIssue> out, List<String> ids, Set<String> resolvable) {
        for (String id : P11ValidationSupport.safe(ids)) {
            if (!resolvable.contains(id)) {
                out.add(blocker("P11_EVIDENCE_UNRESOLVED", List.of(id),
                        "证据 ID 无法在当前 canonical 来源图解析", P11ValidationSupport.FACT_REPAIR));
            }
        }
    }

    private static String resultRepair(String block) {
        return switch (block) {
            case "judgment" -> "STEP4/P06";
            case "lawApply" -> "STEP4/P07";
            case "opinion" -> "STEP4/P08";
            case "evidence" -> "STEP4/P09";
            case "extend" -> "STEP4/P10";
            default -> P11ValidationSupport.RESULT_REPAIR;
        };
    }

    private static P11QualityIssue blocker(String code, List<String> ids, String message, String repair) {
        return P11ValidationSupport.blocker(code, ids, message, repair);
    }
}
