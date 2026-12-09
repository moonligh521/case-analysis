package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

final class P11SourceRefPolicy {
    private static final Pattern VERSIONED_RULE =
            Pattern.compile("^[A-Z0-9_]+:[0-9]+\\.[0-9]+\\.[0-9]+:[A-Z0-9_]+$");

    private P11SourceRefPolicy() {}

    static boolean valid(SourceRef ref, P11ValidationContext context) {
        if (ref == null || ref.type() == null) return false;
        return switch (ref.type()) {
            case MATERIAL_SEGMENT -> material(ref);
            case RETRIEVAL_HIT -> retrieval(ref, context);
            case USER_STATEMENT -> StringUtils.hasText(ref.refId()) && StringUtils.hasText(ref.quote());
            case LAWYER_CONFIRMATION -> StringUtils.hasText(ref.refId());
            case UPSTREAM_OBJECT -> StringUtils.hasText(ref.refId())
                    && P11ValidationSupport.canonicalIds(context).contains(ref.refId());
            case RULE -> StringUtils.hasText(ref.refId()) && VERSIONED_RULE.matcher(ref.refId()).matches();
        };
    }

    static boolean hasValid(Iterable<SourceRef> refs, P11ValidationContext context) {
        if (refs == null) return false;
        for (SourceRef ref : refs) if (valid(ref, context)) return true;
        return false;
    }

    private static boolean material(SourceRef ref) {
        return (StringUtils.hasText(ref.attachmentId()) || StringUtils.hasText(ref.fileName()))
                && ref.pageFrom() != null && ref.pageTo() != null
                && ref.pageFrom() > 0 && ref.pageTo() >= ref.pageFrom()
                && (StringUtils.hasText(ref.refId()) || StringUtils.hasText(ref.factId()));
    }

    private static boolean retrieval(SourceRef ref, P11ValidationContext context) {
        if (!StringUtils.hasText(ref.refId())) return false;
        AuthorityRef authority = context.allAuthorityRefs().stream()
                .filter(a -> a != null && ref.refId().equals(a.getRetrievalHitId()))
                .findFirst().orElse(null);
        return authority != null
                && StringUtils.hasText(authority.getTitle())
                && StringUtils.hasText(authority.getArticleOrCaseNo())
                && StringUtils.hasText(authority.getTextAnchor());
    }
}
