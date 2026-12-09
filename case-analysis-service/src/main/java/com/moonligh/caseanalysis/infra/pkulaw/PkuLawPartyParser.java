package com.moonligh.caseanalysis.infra.pkulaw;

import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 从标题 / 审理经过推断原告、被告；与 MCP AgentDic 合并，不覆盖已有角色。
 */
final class PkuLawPartyParser {

    private static final Pattern DOC_SUFFIX = Pattern.compile(
            "(?:一审|二审|再审审查|再审)?(?:民事|刑事|行政)?(?:判决书|裁定书|调解书)$");
    private static final Pattern CASE_WORD = Pattern.compile("(?:一案|案)$");
    private static final Pattern CAUSE_SUFFIX = Pattern.compile(
            "(?:买卖合同纠纷|借款合同纠纷|房屋租赁合同纠纷|民间借贷纠纷|合同纠纷|纠纷)$");
    private static final Pattern TRIAL = Pattern.compile(
            "原告(.+?)与被告(.+?)(?:买卖合同纠纷|借款合同纠纷|房屋租赁合同纠纷|民间借贷纠纷|合同纠纷|纠纷)?一案");
    private static final Pattern SU = Pattern.compile("^(.+?)诉(.+)$");
    private static final Pattern YU = Pattern.compile("^(.+?)与(.+)$");

    private PkuLawPartyParser() {
    }

    static List<CaseParty> infer(String title, String trialProcess) {
        List<CaseParty> fromTrial = fromTrial(trialProcess);
        if (!fromTrial.isEmpty()) {
            return fromTrial;
        }
        return fromTitle(title);
    }

    static List<CaseParty> merge(List<CaseParty> existing, String title, String trialProcess) {
        List<CaseParty> out = new ArrayList<>();
        addUnique(out, existing);
        addUnique(out, infer(title, trialProcess));
        return out;
    }

    private static List<CaseParty> fromTrial(String trialProcess) {
        if (!StringUtils.hasText(trialProcess)) {
            return List.of();
        }
        Matcher m = TRIAL.matcher(trialProcess);
        if (!m.find()) {
            return List.of();
        }
        return litigants(m.group(1), m.group(2));
    }

    private static List<CaseParty> fromTitle(String title) {
        if (!StringUtils.hasText(title)) {
            return List.of();
        }
        String t = title.trim();
        t = DOC_SUFFIX.matcher(t).replaceAll("");
        t = CASE_WORD.matcher(t).replaceAll("");
        t = CAUSE_SUFFIX.matcher(t).replaceAll("");
        t = t.trim();
        Matcher su = SU.matcher(t);
        if (su.matches()) {
            return litigants(su.group(1), su.group(2));
        }
        Matcher yu = YU.matcher(t);
        if (yu.matches()) {
            return litigants(yu.group(1), yu.group(2));
        }
        return List.of();
    }

    private static List<CaseParty> litigants(String plaintiffRaw, String defendantRaw) {
        List<CaseParty> out = new ArrayList<>();
        for (String name : splitNames(plaintiffRaw)) {
            out.add(CaseParty.of(CaseParty.ROLE_PLAINTIFF, name, null));
        }
        for (String name : splitNames(defendantRaw)) {
            out.add(CaseParty.of(CaseParty.ROLE_DEFENDANT, name, null));
        }
        return out;
    }

    private static List<String> splitNames(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String p : raw.trim().split("[;；、,，]")) {
            String name = p.trim();
            if (StringUtils.hasText(name)) {
                out.add(name);
            }
        }
        return out;
    }

    private static void addUnique(List<CaseParty> out, List<CaseParty> incoming) {
        if (incoming == null) {
            return;
        }
        for (CaseParty p : incoming) {
            if (p == null || !StringUtils.hasText(p.getName())) {
                continue;
            }
            if (containsNameRole(out, p)) {
                continue;
            }
            out.add(p);
        }
    }

    private static boolean containsNameRole(List<CaseParty> out, CaseParty p) {
        for (CaseParty e : out) {
            if (p.getName().equals(e.getName())
                    && (p.getRole() == null || p.getRole().equals(e.getRole()))) {
                return true;
            }
        }
        return false;
    }
}
