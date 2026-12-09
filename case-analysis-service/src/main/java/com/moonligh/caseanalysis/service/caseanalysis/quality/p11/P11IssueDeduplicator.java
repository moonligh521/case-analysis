package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class P11IssueDeduplicator {
    private P11IssueDeduplicator() {}

    public static void normalize(CaseGuardResult guard) {
        if (guard == null || guard.getIssueItems() == null) return;
        Map<String, CaseGuardIssue> merged = new LinkedHashMap<>();
        for (CaseGuardIssue issue : guard.getIssueItems()) {
            if (issue == null) continue;
            String key = key(issue);
            CaseGuardIssue existing = merged.get(key);
            if (existing == null) {
                merged.put(key, issue);
            } else {
                merged.put(key, prefer(existing, issue));
            }
        }
        guard.setIssueItems(new ArrayList<>(merged.values()));
        guard.setIssues(guard.getIssueItems().stream()
                .map(CaseGuardIssue::getMessage).filter(java.util.Objects::nonNull).distinct().toList());
    }

    private static String key(CaseGuardIssue issue) {
        return category(issue.getCode()) + "|" + target(issue);
    }

    private static String category(String code) {
        if (code == null) return "UNKNOWN";
        if (Set.of("P11_TAB_NOT_SUCCESS", "RESULT_TAB_FAILED", "BLOCKED_DEGRADED").contains(code)) {
            return "TAB_FAILURE";
        }
        if (code.contains("STALE")) return "STALE";
        return code;
    }

    private static String target(CaseGuardIssue issue) {
        List<String> ids = issue.getRelatedIds() == null ? List.of() : issue.getRelatedIds();
        for (String tab : List.of("judgment", "lawApply", "opinion", "evidence", "extend")) {
            if (ids.stream().anyMatch(id -> tab.equalsIgnoreCase(id))) return tab;
            String path = String.valueOf(issue.getFieldPath()).toLowerCase(java.util.Locale.ROOT);
            if (path.contains(tab.toLowerCase(java.util.Locale.ROOT))) return tab;
        }
        if (!ids.isEmpty()) return ids.stream().sorted().toList().toString();
        return String.valueOf(issue.getFieldPath());
    }

    private static CaseGuardIssue prefer(CaseGuardIssue left, CaseGuardIssue right) {
        int leftSeverity = "BLOCK".equalsIgnoreCase(left.getSeverity()) ? 2 : 1;
        int rightSeverity = "BLOCK".equalsIgnoreCase(right.getSeverity()) ? 2 : 1;
        CaseGuardIssue winner;
        if (rightSeverity != leftSeverity) {
            winner = rightSeverity > leftSeverity ? right : left;
        } else if (deterministic(right) != deterministic(left)) {
            winner = deterministic(right) ? right : left;
        } else {
            winner = left;
        }
        if (sameClass(left, right)) {
            String earliest = earlier(left.getRepairStep(), right.getRepairStep());
            winner.setRepairStep(earliest);
            winner.setReRunHint(earliest);
        }
        return winner;
    }

    private static boolean deterministic(CaseGuardIssue issue) {
        return "DETERMINISTIC".equals(issue.getSource());
    }

    private static boolean sameClass(CaseGuardIssue left, CaseGuardIssue right) {
        return String.valueOf(left.getSource()).equals(String.valueOf(right.getSource()))
                && String.valueOf(left.getSeverity()).equalsIgnoreCase(String.valueOf(right.getSeverity()));
    }

    private static String earlier(String left, String right) {
        if (left == null) return right;
        if (right == null) return left;
        return rank(left) <= rank(right) ? left : right;
    }

    private static int rank(String step) {
        if (step.contains("STEP1")) return 1;
        if (step.contains("STEP2")) return 2;
        if (step.contains("STEP3")) return 3;
        if (step.contains("STEP4")) return 4;
        return 5;
    }
}
