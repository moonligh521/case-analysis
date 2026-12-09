package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 主体名称冲突待核：材料/成果中出现与案情当事人不完全一致的公司名时打待核门禁，并回写核验闭环。
 */
@Component
@RequiredArgsConstructor
public class PartyNameConsistencyGate {

    private static final Pattern COMPANY = Pattern.compile(
            "([\\u4e00-\\u9fa5A-Za-z0-9]{2,40}(?:有限责任公司|股份有限公司|有限公司|公司|创科))");

    private final PartyIdentityVerification partyIdentityVerification;

    public void enforce(
            CaseAnalysisResults results, CaseOrganizeSnapshot organize, CaseGuardResult guard) {
        enforce(results, organize, guard, null);
    }

    public void enforce(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            CaseGuardResult guard,
            CaseAnalysisSessionDocument doc) {
        if (results == null || organize == null || guard == null) {
            return;
        }
        Set<String> known = knownParties(organize);
        if (known.isEmpty()) {
            return;
        }
        Set<String> mentioned = extractCompanyNames(results);
        List<String> conflicts = new ArrayList<>();
        for (String name : mentioned) {
            if (!StringUtils.hasText(name) || matchesKnown(name, known)) {
                continue;
            }
            if (sharesRegionTokenButDifferentEntity(name, known)) {
                conflicts.add(name);
            }
        }
        if (conflicts.isEmpty()) {
            return;
        }
        if (doc != null && partyIdentityVerification != null) {
            partyIdentityVerification.verifyAndPersist(doc, organize, conflicts);
        }
        addPendingVerify(
                guard,
                "PARTY_NAME_PENDING_VERIFY",
                "organize.parties",
                "evidence",
                "主体名称待核：材料/成果出现「"
                        + String.join("、", conflicts)
                        + "」，与案情当事人「"
                        + String.join("、", known)
                        + "」不一致",
                "需人工核对合同当事人与材料主体是否为同一主体；核验前不得将其视为同一主体，无需仅为此重跑成果");
    }

    private static Set<String> knownParties(CaseOrganizeSnapshot organize) {
        Set<String> out = new LinkedHashSet<>();
        addAll(out, organize.getPlaintiffs());
        addAll(out, organize.getDefendants());
        return out;
    }

    private static void addAll(Set<String> out, List<String> names) {
        if (names == null) {
            return;
        }
        for (String n : names) {
            if (StringUtils.hasText(n)) {
                out.add(n.trim());
            }
        }
    }

    private static Set<String> extractCompanyNames(CaseAnalysisResults results) {
        Set<String> out = new LinkedHashSet<>();
        if (results.getEvidence() != null) {
            scanRows(out, results.getEvidence().getExisting());
            scanRows(out, results.getEvidence().getToCollect());
        }
        if (results.getOpinion() != null && results.getOpinion().getSections() != null) {
            for (Map<String, Object> sec : results.getOpinion().getSections()) {
                if (sec == null) {
                    continue;
                }
                scanText(out, str(sec.get("body")) + str(sec.get("content")));
            }
        }
        return out;
    }

    private static void scanRows(Set<String> out, List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            scanText(out, str(row.get("name")) + str(row.get("purpose")) + str(row.get("title")));
        }
    }

    private static void scanText(Set<String> out, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        Matcher m = COMPANY.matcher(text);
        while (m.find()) {
            String name = m.group(1).trim();
            if (name.length() >= 3) {
                out.add(name);
            }
        }
    }

    private static boolean matchesKnown(String name, Set<String> known) {
        for (String k : known) {
            if (k.equals(name) || k.contains(name) || name.contains(k)) {
                return true;
            }
            // 去掉「有限公司」后缀再比一次
            String nk = stripCompanySuffix(k);
            String nn = stripCompanySuffix(name);
            if (StringUtils.hasText(nk) && nk.equals(nn)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 同城/同字头但主体字号不同，如「苏州有限公司」vs「苏州创科」。
     */
    private static boolean sharesRegionTokenButDifferentEntity(String name, Set<String> known) {
        for (String k : known) {
            String region = sharedPrefixToken(k, name);
            if (!StringUtils.hasText(region) || region.length() < 2) {
                continue;
            }
            String restKnown = stripCompanySuffix(k).replace(region, "");
            String restMentioned = stripCompanySuffix(name).replace(region, "");
            if (!restKnown.equals(restMentioned)) {
                return true;
            }
        }
        return false;
    }

    private static String sharedPrefixToken(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        if (i < 2) {
            return "";
        }
        return a.substring(0, i);
    }

    private static String stripCompanySuffix(String name) {
        if (!StringUtils.hasText(name)) {
            return "";
        }
        return name.replace("有限责任公司", "")
                .replace("股份有限公司", "")
                .replace("有限公司", "")
                .replace("公司", "")
                .trim();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static void addPendingVerify(
            CaseGuardResult guard,
            String code,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard == null) {
            return;
        }
        guard.ensureMutableIssueLists();
        for (CaseGuardIssue it : guard.getIssueItems()) {
            if (it != null && code.equals(it.getCode())) {
                return;
            }
        }
        CaseGuardIssue issue = new CaseGuardIssue(code, "WARN", fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        if (!guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        if (guard.getPassed() == null) {
            guard.setPassed(true);
        }
        if (!"FAILED".equalsIgnoreCase(guard.getStatus())
                && !"BLOCKED".equalsIgnoreCase(guard.getStatus())) {
            guard.setStatus("PASSED_WITH_WARNINGS");
        }
    }
}
