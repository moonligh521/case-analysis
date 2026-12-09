package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P05 输出本地校验与修复：authorityRefs 必须落在快照 A_PRIMARY 白名单；
 * 正文中的法条模式也须能匹配快照；禁止 UNPROVEN 写成既成；禁止 B/C 级当作法定依据。
 */
@Component
public class P05OutputValidator {

    /** 《法规名》第N条，或 …法/解释/规定/条例/法典 第N条 */
    private static final Pattern STATUTE_CITATION = Pattern.compile(
            "《([^》]{2,80})》\\s*第(\\d+)条|([\\u4e00-\\u9fffA-Za-z0-9]{2,40}(?:法|解释|规定|条例|法典))第(\\d+)条");

    public List<CaseDisputeItem> validateAndRepair(
            List<CaseDisputeItem> disputes, LegalResearchSnapshot snapshot) {
        return validateAndRepair(disputes, null, snapshot);
    }

    /**
     * @param templates 同序模板阐述；authorityRefs/正文法源校验失败时整条回落模板并只保留快照 A 级引用
     */
    public List<CaseDisputeItem> validateAndRepair(
            List<CaseDisputeItem> disputes,
            List<CaseDisputeItem> templates,
            LegalResearchSnapshot snapshot) {
        if (disputes == null || disputes.isEmpty()) {
            return disputes == null ? List.of() : disputes;
        }
        Map<String, CaseDisputeItem> templateById = indexById(templates);
        Set<String> primaryWhitelist = primaryWhitelist(snapshot);
        Set<String> citationKeys = primaryCitationKeys(snapshot);
        List<CaseDisputeItem> out = new ArrayList<>();
        for (CaseDisputeItem item : disputes) {
            if (item == null) {
                continue;
            }
            List<String> refs = item.getAuthorityRefs() == null
                    ? List.of()
                    : new ArrayList<>(item.getAuthorityRefs());
            List<String> accepted = new ArrayList<>();
            boolean rejectedRefs = false;
            for (String ref : refs) {
                String normalized = normalizeRef(ref);
                if (!StringUtils.hasText(normalized)) {
                    continue;
                }
                if (primaryWhitelist.contains(normalized)
                        || primaryWhitelist.contains(stripAuthorityPrefix(normalized))) {
                    accepted.add(normalized.contains("/")
                            ? normalized.substring(normalized.indexOf('/') + 1)
                            : normalized);
                } else {
                    rejectedRefs = true;
                }
            }
            String elaboration = item.getElaboration() == null ? "" : item.getElaboration();
            boolean rejectedText = hasUnmatchedStatuteCitation(elaboration, citationKeys);
            boolean rejectedNonPrimary = snapshot != null && usesNonPrimaryAsLaw(elaboration, snapshot);

            if (rejectedRefs || rejectedText || rejectedNonPrimary) {
                CaseDisputeItem template = templateById.get(item.getId());
                if (template != null && StringUtils.hasText(template.getElaboration())) {
                    item.setElaboration(template.getElaboration());
                } else {
                    item.setElaboration(repairElaboration("", snapshot));
                }
                item.setAuthorityRefs(new ArrayList<>(snapshotPrimaryIds(snapshot)));
                String reason;
                if (rejectedRefs) {
                    reason = "authorityRefs 含快照外或非 A_PRIMARY 引用";
                } else if (rejectedText) {
                    reason = "阐述正文含快照外法条表述";
                } else {
                    reason = "阐述引用了非 A_PRIMARY 材料";
                }
                item.setElaboration(item.getElaboration() + "\n【系统校正】" + reason + "，已回落模板法源。");
            } else {
                item.setAuthorityRefs(accepted);
                item.setElaboration(repairElaboration(elaboration, snapshot));
            }
            if (!StringUtils.hasText(item.getFactBasis()) && snapshot != null) {
                item.setFactBasis("须结合未证明要件与补证清单审慎论证，不得推定条件已成就。");
            }
            out.add(item);
        }
        return out;
    }

    /** 从正文提取法条引用，任一无法匹配快照 A_PRIMARY 则 true。 */
    static boolean hasUnmatchedStatuteCitation(String text, Set<String> citationKeys) {
        if (!StringUtils.hasText(text) || citationKeys == null || citationKeys.isEmpty()) {
            // 无白名单时不因正文法条模式误杀；有白名单才强制比对
            return false;
        }
        String scrubbed = text.replaceAll("【系统校正】[^\n]*", "");
        Matcher m = STATUTE_CITATION.matcher(scrubbed);
        while (m.find()) {
            String law = m.group(1) != null ? m.group(1) : m.group(3);
            String no = m.group(2) != null ? m.group(2) : m.group(4);
            if (!matchesCitationKey(law, no, citationKeys)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesCitationKey(String law, String articleNoDigits, Set<String> citationKeys) {
        if (!StringUtils.hasText(law) || !StringUtils.hasText(articleNoDigits)) {
            return false;
        }
        String key = normalizeLawName(law) + "|" + articleNoDigits.trim();
        if (citationKeys.contains(key)) {
            return true;
        }
        // 允许简称：白名单 key 的 law 部分包含提取名，或反之
        for (String allowed : citationKeys) {
            int pipe = allowed.indexOf('|');
            if (pipe <= 0) {
                continue;
            }
            String allowedLaw = allowed.substring(0, pipe);
            String allowedNo = allowed.substring(pipe + 1);
            if (!allowedNo.equals(articleNoDigits.trim())) {
                continue;
            }
            if (allowedLaw.contains(normalizeLawName(law)) || normalizeLawName(law).contains(allowedLaw)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> primaryCitationKeys(LegalResearchSnapshot snapshot) {
        Set<String> keys = new LinkedHashSet<>();
        if (snapshot == null || snapshot.citations() == null) {
            return keys;
        }
        for (AuthorityCitation c : snapshot.citations()) {
            if (c == null || c.level() != AuthorityLevel.A_PRIMARY) {
                continue;
            }
            String digits = extractArticleDigits(c.articleNo());
            if (StringUtils.hasText(c.authorityName()) && StringUtils.hasText(digits)) {
                keys.add(normalizeLawName(c.authorityName()) + "|" + digits);
            }
            if (StringUtils.hasText(c.citationText())) {
                Matcher m = STATUTE_CITATION.matcher(c.citationText());
                if (m.find()) {
                    String law = m.group(1) != null ? m.group(1) : m.group(3);
                    String no = m.group(2) != null ? m.group(2) : m.group(4);
                    if (StringUtils.hasText(law) && StringUtils.hasText(no)) {
                        keys.add(normalizeLawName(law) + "|" + no);
                    }
                }
            }
        }
        return keys;
    }

    private static String extractArticleDigits(String articleNo) {
        if (!StringUtils.hasText(articleNo)) {
            return "";
        }
        Matcher m = Pattern.compile("(\\d+)").matcher(articleNo);
        return m.find() ? m.group(1) : "";
    }

    private static String normalizeLawName(String name) {
        return name == null
                ? ""
                : name.replace("中华人民共和国", "")
                        .replace("《", "")
                        .replace("》", "")
                        .replaceAll("\\s+", "")
                        .trim();
    }

    private static Map<String, CaseDisputeItem> indexById(List<CaseDisputeItem> templates) {
        Map<String, CaseDisputeItem> map = new LinkedHashMap<>();
        if (templates == null) {
            return map;
        }
        for (CaseDisputeItem t : templates) {
            if (t != null && StringUtils.hasText(t.getId())) {
                map.put(t.getId(), t);
            }
        }
        return map;
    }

    private static Set<String> primaryWhitelist(LegalResearchSnapshot snapshot) {
        Set<String> ids = new LinkedHashSet<>();
        if (snapshot == null || snapshot.citations() == null) {
            return ids;
        }
        for (AuthorityCitation c : snapshot.citations()) {
            if (c == null || c.level() != AuthorityLevel.A_PRIMARY) {
                continue;
            }
            if (StringUtils.hasText(c.articleId())) {
                ids.add(c.articleId());
                if (StringUtils.hasText(c.authorityId())) {
                    ids.add(c.authorityId() + "/" + c.articleId());
                }
            }
        }
        return ids;
    }

    private static List<String> snapshotPrimaryIds(LegalResearchSnapshot snapshot) {
        List<String> ids = new ArrayList<>();
        if (snapshot == null || snapshot.citations() == null) {
            return ids;
        }
        for (AuthorityCitation c : snapshot.citations()) {
            if (c != null && c.level() == AuthorityLevel.A_PRIMARY && StringUtils.hasText(c.articleId())) {
                ids.add(c.articleId());
            }
        }
        return ids;
    }

    private static String normalizeRef(String ref) {
        return ref == null ? "" : ref.trim();
    }

    private static String stripAuthorityPrefix(String ref) {
        int slash = ref.indexOf('/');
        return slash >= 0 && slash < ref.length() - 1 ? ref.substring(slash + 1) : ref;
    }

    private static String repairElaboration(String text, LegalResearchSnapshot snapshot) {
        String t = text;
        if (!StringUtils.hasText(t)) {
            return "【审慎结论】相关付款/验收条件证据未齐备时，不得认定债务已到期或请求应全额支持；"
                    + "请按待核项补证后再作终局判断。";
        }
        String lower = t.toLowerCase(Locale.ROOT);
        t = t.replace("到货验收即终验合格", "到货/初验不得替代终验")
                .replace("初验合格即终验合格", "初验不得替代终验");
        if (containsUnsafeDueClaim(lower)) {
            t = t + "\n【系统校正】存在未证明付款/验收条件时，不得将债务径行认定为已到期。";
        }
        if (!t.contains("补证") && !t.contains("待核") && !t.contains("未证明")) {
            t = t + "\n【补证动作】请核对结构化待核项并补充相应材料。";
        }
        return t;
    }

    private static boolean containsUnsafeDueClaim(String lower) {
        return (lower.contains("已到期") || lower.contains("应当全额支付") || lower.contains("付款条件已成就"))
                && (lower.contains("未证明") || lower.contains("待核") || lower.contains("尚无")
                        || lower.contains("未提交") || lower.contains("未提供"));
    }

    private static boolean usesNonPrimaryAsLaw(String text, LegalResearchSnapshot snapshot) {
        if (snapshot.citations() == null) {
            return false;
        }
        for (AuthorityCitation c : snapshot.citations()) {
            if (c.level() == AuthorityLevel.A_PRIMARY) {
                continue;
            }
            if (StringUtils.hasText(c.citationText()) && text.contains(c.citationText())) {
                return true;
            }
        }
        return false;
    }
}
