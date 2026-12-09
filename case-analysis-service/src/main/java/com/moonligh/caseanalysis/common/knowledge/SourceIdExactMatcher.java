package com.moonligh.caseanalysis.common.knowledge;

import java.util.List;

/**
 * sourceId（检索 retrievalHitId）精确命中。提供 sourceId 的引用不得回退到名称、条号或案号，
 * 以免将本轮检索外的引用误认为命中。
 */
public final class SourceIdExactMatcher {

    private SourceIdExactMatcher() {}

    public static boolean matchesStatute(CitationClaim claim, List<StatuteHit> hits) {
        if (claim == null || hits == null) {
            return false;
        }
        if (hasText(claim.sourceId())) {
            for (StatuteHit hit : hits) {
                if (hit != null && claim.sourceId().equals(hit.sourceId())) {
                    return true;
                }
            }
            return false;
        }
        String name = claim.lawName();
        String article = claim.articleNo();
        if (!hasText(name)) {
            return false;
        }
        for (StatuteHit hit : hits) {
            if (hit == null || !hasText(hit.lawName())) {
                continue;
            }
            if (namesAlign(name, hit.lawName()) && articleNoAlign(article, hit.articleNo())) {
                return true;
            }
        }
        return false;
    }

    public static boolean matchesCase(CitationClaim claim, List<CaseHit> hits) {
        if (claim == null || hits == null) {
            return false;
        }
        if (hasText(claim.sourceId())) {
            for (CaseHit hit : hits) {
                if (hit != null && claim.sourceId().equals(hit.sourceId())) {
                    return true;
                }
            }
            return false;
        }
        String caseNo = claim.caseNo();
        String title = claim.title();
        String court = claim.court();
        String date = claim.date();
        for (CaseHit hit : hits) {
            if (hit == null) {
                continue;
            }
            if (hasText(caseNo) && caseNo.equals(hit.caseNo())) {
                return true;
            }
            if (hasText(title) && title.equals(hit.title())
                    && hasText(court) && court.equals(hit.court())
                    && (eqDate(date, hit.decisionDate()) || eqDate(date, hit.issueDate()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean namesAlign(String a, String b) {
        if (!hasText(a) || !hasText(b)) {
            return false;
        }
        return a.contains(b) || b.contains(a);
    }

    private static boolean articleNoAlign(String a, String b) {
        String sa = a == null ? "" : a;
        String sb = b == null ? "" : b;
        if (!hasText(sa) && !hasText(sb)) {
            return true;
        }
        if (!hasText(sa) || !hasText(sb)) {
            return false;
        }
        String na = sa.replaceAll("[第条条款项\\s]", "");
        String nb = sb.replaceAll("[第条条款项\\s]", "");
        return na.equals(nb) || na.contains(nb) || nb.contains(na);
    }

    private static boolean eqDate(String a, String b) {
        return hasText(a) && a.equals(b);
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
