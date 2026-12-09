package com.moonligh.caseanalysis.service.caseanalysis.research;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Pure validator from retrieval hits to auditable authority refs. */
@Component
public class AuthorityRefVerifier {
    public record Verification(
            ResearchQuestion question,
            List<AuthorityRef> authorityRefs,
            List<AuthorityRef> auditRefs) {}

    public Verification verify(
            ResearchQuestion question,
            List<DocumentPanelItem> normativeHits,
            List<DocumentPanelItem> caseHits,
            String sessionId,
            String revision) {
        ResearchQuestion resultQuestion = copyQuestion(question);
        List<AuthorityRef> audit = new ArrayList<>();
        for (DocumentPanelItem item : safe(normativeHits)) {
            audit.add(toNormative(item, resultQuestion, sessionId, revision));
        }
        for (DocumentPanelItem item : safe(caseHits)) {
            audit.add(toCase(item, resultQuestion, sessionId, revision));
        }
        List<AuthorityRef> verified = onlyVerified(audit);
        boolean normativeRaw = normativeHits != null && !normativeHits.isEmpty();
        boolean normativeVerified = verified.stream()
                .anyMatch(ref -> ref.getAuthorityType() == AuthorityRef.AuthorityType.NORMATIVE);
        boolean caseVerified = verified.stream()
                .anyMatch(ref -> ref.getAuthorityType() == AuthorityRef.AuthorityType.CASE);
        if (!normativeVerified) {
            boolean important = resultQuestion != null
                    && (resultQuestion.getPriority() == ResearchQuestion.Priority.CRITICAL
                            || resultQuestion.getPriority() == ResearchQuestion.Priority.HIGH);
            resultQuestion.setCoverageStatus(normativeRaw && important
                    ? ResearchQuestion.CoverageStatus.CRITICAL_GAP
                    : ResearchQuestion.CoverageStatus.NO_AUTHORITY);
        } else if (resultQuestion.getExpectedAuthorityType() == ResearchQuestion.ExpectedAuthorityType.BOTH
                && !caseVerified) {
            resultQuestion.setCoverageStatus(ResearchQuestion.CoverageStatus.PARTIAL);
        } else {
            resultQuestion.setCoverageStatus(ResearchQuestion.CoverageStatus.COMPLETE);
        }
        return new Verification(resultQuestion, verified, List.copyOf(audit));
    }

    /** Legacy supplier facade; ordering remains explicit and the input question is not mutated. */
    public Verification verify(
            ResearchQuestion question,
            Supplier<List<DocumentPanelItem>> normativeSearch,
            Supplier<List<DocumentPanelItem>> caseSearch,
            Consumer<String> audit,
            String sessionId,
            String revision) {
        List<DocumentPanelItem> normative = safeGet(normativeSearch);
        if (audit != null) audit.accept("normative-processed");
        List<DocumentPanelItem> cases = question != null
                        && question.getExpectedAuthorityType() != ResearchQuestion.ExpectedAuthorityType.NORMATIVE
                ? safeGet(caseSearch)
                : List.of();
        return verify(question, normative, cases, sessionId, revision);
    }

    public List<AuthorityRef> onlyVerified(List<AuthorityRef> refs) {
        return safe(refs).stream()
                .filter(java.util.Objects::nonNull)
                .filter(ref -> ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED)
                .toList();
    }

    private static AuthorityRef toNormative(
            DocumentPanelItem item, ResearchQuestion question, String sessionId, String revision) {
        AuthorityRef ref = base(item, question, sessionId, revision);
        ref.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        ref.setTitle(item == null ? null : item.getName());
        ref.setArticleOrCaseNo(item == null ? null : item.getArticleNo());
        ref.setEffectiveStatus(item == null ? null : firstText(item.getTimeliness(), item.getEffectiveness()));
        ref.setTextAnchor(item == null ? null : item.getContent());
        ref.setValidationStatus(validateNormative(item, ref));
        return ref;
    }

    private static AuthorityRef.ValidationStatus validateNormative(
            DocumentPanelItem item, AuthorityRef ref) {
        if (item == null || !StringUtils.hasText(ref.getRetrievalHitId())
                || !StringUtils.hasText(ref.getTitle()) || !StringUtils.hasText(ref.getArticleOrCaseNo())) {
            return AuthorityRef.ValidationStatus.INVALID;
        }
        String status = ref.getEffectiveStatus() == null ? "" : ref.getEffectiveStatus();
        if (status.contains("失效") || status.contains("废止") || status.contains("征求意见")) {
            return AuthorityRef.ValidationStatus.INVALID;
        }
        String normalizedStatus = status.trim().toUpperCase(java.util.Locale.ROOT);
        boolean validityConfirmed = normalizedStatus.equals("CURRENT")
                || normalizedStatus.equals("VALID")
                || status.contains("现行有效")
                || status.contains("有效施行")
                || status.equals("有效");
        if (Boolean.TRUE.equals(item.getHistoricalCandidate())
                || !validityConfirmed
                || !StringUtils.hasText(ref.getTextAnchor())
                || ref.getTextAnchor().trim().length() < 40) {
            return AuthorityRef.ValidationStatus.UNRESOLVED;
        }
        return AuthorityRef.ValidationStatus.VERIFIED;
    }

    private static AuthorityRef toCase(
            DocumentPanelItem item, ResearchQuestion question, String sessionId, String revision) {
        AuthorityRef ref = base(item, question, sessionId, revision);
        ref.setAuthorityType(AuthorityRef.AuthorityType.CASE);
        ref.setTitle(item == null ? null : item.getTitle());
        ref.setArticleOrCaseNo(item == null ? null : item.getCaseNo());
        ref.setEffectiveStatus(item == null ? null : firstText(item.getDecisionDate(), item.getIssueDate()));
        ref.setTextAnchor(item == null ? null
                : firstText(item.getCourtOpinion(), item.getSummary(), item.getCaseOverview()));
        boolean valid = item != null
                && StringUtils.hasText(ref.getRetrievalHitId())
                && StringUtils.hasText(ref.getTitle())
                && StringUtils.hasText(ref.getArticleOrCaseNo())
                && StringUtils.hasText(item.getCourt())
                && StringUtils.hasText(ref.getEffectiveStatus())
                && StringUtils.hasText(ref.getTextAnchor());
        ref.setValidationStatus(valid
                ? AuthorityRef.ValidationStatus.VERIFIED
                : AuthorityRef.ValidationStatus.UNRESOLVED);
        return ref;
    }

    private static AuthorityRef base(
            DocumentPanelItem item, ResearchQuestion question, String sessionId, String revision) {
        AuthorityRef ref = new AuthorityRef();
        ref.setRetrievalHitId(item == null ? null : item.getRetrievalHitId());
        ref.setAuthorityId(ref.getRetrievalHitId());
        ref.setEffectiveCheckedAt(Instant.now());
        ref.setRqId(question == null ? null : question.getRqId());
        ref.setIssueIds(question == null || question.getIssueIds() == null
                ? List.of() : new ArrayList<>(question.getIssueIds()));
        ref.setSessionId(sessionId);
        ref.setRevision(revision);
        ref.setCreatedAt(Instant.now());
        String anchor = item == null ? "" : firstText(item.getContent(), item.getSummary(), item.getCourtOpinion());
        ref.setQuotedTextDigest(StringUtils.hasText(anchor) ? Integer.toHexString(anchor.hashCode()) : null);
        String refId = StringUtils.hasText(ref.getRetrievalHitId())
                ? ref.getRetrievalHitId()
                : "unresolved:" + (question == null ? "rq" : question.getRqId()) + ":" + Integer.toHexString(anchor.hashCode());
        ref.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, null, anchor, null, SourceRefType.RETRIEVAL_HIT, refId)));
        return ref;
    }

    private static ResearchQuestion copyQuestion(ResearchQuestion source) {
        ResearchQuestion copy = new ResearchQuestion();
        if (source == null) return copy;
        copy.setRqId(source.getRqId());
        copy.setQuery(source.getQuery());
        copy.setDomain(source.getDomain());
        copy.setScenarioCode(source.getScenarioCode());
        copy.setIssueIds(new ArrayList<>(source.getIssueIds()));
        copy.setElementIds(new ArrayList<>(source.getElementIds()));
        copy.setElementCodes(new ArrayList<>(source.getElementCodes()));
        copy.setType(source.getType());
        copy.setPriority(source.getPriority());
        copy.setExpectedAuthorityType(source.getExpectedAuthorityType());
        copy.setCoverageStatus(source.getCoverageStatus());
        copy.setCoverageNotes(new ArrayList<>(
                source.getCoverageNotes() == null ? List.of() : source.getCoverageNotes()));
        copy.setSessionId(source.getSessionId());
        copy.setRevision(source.getRevision());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setSourceRefs(new ArrayList<>(source.getSourceRefs()));
        return copy;
    }

    private static List<DocumentPanelItem> safeGet(Supplier<List<DocumentPanelItem>> supplier) {
        return supplier == null ? List.of() : safe(supplier.get());
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String firstText(String... values) {
        for (String value : values) if (StringUtils.hasText(value)) return value.trim();
        return "";
    }
}
