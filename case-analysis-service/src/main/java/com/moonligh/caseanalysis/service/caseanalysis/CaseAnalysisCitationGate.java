package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 引用门禁：剥离未命中检索集的案号/条号表述。
 * <p>检索空时 lawApply.emptyHint / judgment.note 置「暂无数据」；
 * 对应 resultsMeta 终态 NO_DATA 由 {@link CaseAnalysisResultVersionSupport#finalizeTabMeta} 写入。
 */
@Component
public class CaseAnalysisCitationGate {

    /** 案号粗匹配 */
    private static final Pattern CASE_NO = Pattern.compile("（\\d{4}）[^\\s】】]{2,40}号");

    /** 「（注：所引…未核验）」类注记 */
    private static final Pattern NOTE_UNVERIFIED =
            Pattern.compile("（注：[^）]*未核验[^）]*）");

    /** 《法规名》第X条 粗匹配 */
    private static final Pattern STATUTE_CITE =
            Pattern.compile("《[^》]{2,80}》第[一二三四五六七八九十百千零〇0-9]+条");

    /**
     * 净化成果：意见正文中未命中的案号替换为「（引用未核验已删除）」。
     */
    public CaseAnalysisResults purify(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        // 空成果直接返回
        if (results == null) {
            // 返回空对象
            return new CaseAnalysisResults();
        }
        // 允许的案号集合
        Set<String> allowedCaseNos = new HashSet<>();
        // 收集案例命中案号
        if (caseHits != null) {
            // 遍历案例
            for (DocumentPanelItem item : caseHits) {
                // 有案号则加入
                if (item != null && StringUtils.hasText(item.getCaseNo())) {
                    // 放入集合
                    allowedCaseNos.add(item.getCaseNo().trim());
                }
            }
        }
        Set<String> allowedStatuteKeys = buildAllowedStatuteKeys(statuteHits);
        // 法规命中为空时，法律适用写暂无数据提示
        boolean noStatute = statuteHits == null || statuteHits.isEmpty();
        // 案例命中为空
        boolean noCase = caseHits == null || caseHits.isEmpty();
        // 取法律适用块
        CaseAnalysisResults.LawApplyBlock law = results.getLawApply();
        // 空则新建
        if (law == null) {
            // 新建块
            law = new CaseAnalysisResults.LawApplyBlock();
            // 写回
            results.setLawApply(law);
        }
        // 两边都空：法律适用写「暂无数据」，清空可能编造的列表
        if (noStatute && noCase) {
            law.setEmptyHint(CaseAnalysisSupport.HINT_NO_DATA);
            law.setStatutes(new ArrayList<>());
            law.setCases(new ArrayList<>());
        }
        CaseAnalysisResults.JudgmentBlock judgment = results.getJudgment();
        if (judgment == null) {
            judgment = new CaseAnalysisResults.JudgmentBlock();
            results.setJudgment(judgment);
        }
        if (noCase) {
            judgment.setNote(CaseAnalysisSupport.HINT_NO_DATA);
            judgment.setSimilarCases(new ArrayList<>());
            judgment.setSupportingFactors(new ArrayList<>());
            judgment.setUnfavorableFactors(new ArrayList<>());
        } else {
            judgment.setNote(CaseAnalysisSupport.HINT_CASE_REF);
            judgment.setSupportingFactors(stripWinRateList(judgment.getSupportingFactors()));
            judgment.setUnfavorableFactors(stripWinRateList(judgment.getUnfavorableFactors()));
        }
        // 净化意见章节文本中的案号
        CaseAnalysisResults.OpinionBlock opinion = results.getOpinion();
        // 有意见才处理
        if (opinion != null && opinion.getSections() != null) {
            // 遍历章节
            for (Map<String, Object> section : opinion.getSections()) {
                // 跳过空
                if (section == null) {
                    // 下一个
                    continue;
                }
                // 取正文
                Object bodyObj = section.get("body");
                // 非字符串跳过
                if (!(bodyObj instanceof String body)) {
                    // 下一个
                    continue;
                }
                // 净化案号
                String cleaned = stripUnverifiedCaseNos(body, allowedCaseNos);
                // 法条：无命中全剥；有命中则白名单外剥离（律师 1.2）
                if (noStatute) {
                    cleaned = stripUnverifiedStatuteCites(cleaned);
                } else {
                    cleaned = stripUnverifiedStatuteCites(cleaned, allowedStatuteKeys);
                }
                cleaned = scrubDeletedPlaceholders(cleaned, allowedCaseNos);
                // 写回 body / content（避免双字段不一致）
                section.put("body", cleaned);
                Object contentObj = section.get("content");
                if (contentObj instanceof String content && StringUtils.hasText(content)) {
                    String cleanedContent = stripUnverifiedCaseNos(content, allowedCaseNos);
                    if (noStatute) {
                        cleanedContent = stripUnverifiedStatuteCites(cleanedContent);
                    } else {
                        cleanedContent = stripUnverifiedStatuteCites(cleanedContent, allowedStatuteKeys);
                    }
                    section.put("content", scrubDeletedPlaceholders(cleanedContent, allowedCaseNos));
                }
            }
        }
        // 返回净化结果
        return results;
    }

    /**
     * 占位符旁残留案号、重复占位符清理，避免「（引用未核验已删除）（2023）…号」并存。
     */
    String scrubDeletedPlaceholders(String text, Set<String> allowed) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        String cleaned = text;
        cleaned = cleaned.replaceAll(
                "（引用未核验已删除）(?:[，,、；;\\s]*（\\d{4}）[^\\s）]{2,40}号)+", "（引用未核验已删除）");
        cleaned = cleaned.replaceAll(
                "(（\\d{4}）[^\\s）]{2,40}号(?:[，,、；;\\s]*)?)+（引用未核验已删除）", "（引用未核验已删除）");
        cleaned = cleaned.replaceAll("(（引用未核验已删除）\\s*){2,}", "（引用未核验已删除）");
        // 再扫一遍未允许案号（防止占位符清理后漏网）
        cleaned = stripUnverifiedCaseNos(cleaned, allowed);
        return cleaned.replaceAll("\\s{2,}", " ").trim();
    }

    private static final Pattern WIN_RATE =
            Pattern.compile("胜诉概率|胜诉率|败诉率|赢面|法官倾向预测");

    /** 去掉含胜诉概率口径的条目，保留其余因素 */
    public static List<String> stripWinRateList(List<String> in) {
        if (in == null || in.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String s : in) {
            if (!StringUtils.hasText(s)) {
                continue;
            }
            if (WIN_RATE.matcher(s).find()) {
                continue;
            }
            out.add(s);
        }
        return out;
    }

    /** 无检索命中时剥离法条引用与「未核验」注记 */
    String stripUnverifiedStatuteCites(String text) {
        // 空文本
        if (!StringUtils.hasText(text)) {
            return text;
        }
        // 去「（注：所引…未核验）」类注记
        String cleaned = NOTE_UNVERIFIED.matcher(text).replaceAll("");
        // 去《…》第…条
        cleaned = STATUTE_CITE.matcher(cleaned).replaceAll("（引用未核验已删除）");
        // 压缩多余空白
        return cleaned.replaceAll("\\s{2,}", " ").trim();
    }

    /** 有命中时：仅保留白名单内《法》条，其余替换为未核验占位 */
    String stripUnverifiedStatuteCites(String text, Set<String> allowedKeys) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        if (allowedKeys == null || allowedKeys.isEmpty()) {
            return stripUnverifiedStatuteCites(text);
        }
        String cleaned = NOTE_UNVERIFIED.matcher(text).replaceAll("");
        Matcher matcher = STATUTE_CITE.matcher(cleaned);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String cite = matcher.group();
            String repl = statuteAllowed(cite, allowedKeys) ? cite : "（引用未核验已删除）";
            matcher.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        matcher.appendTail(sb);
        return sb.toString().replaceAll("\\s{2,}", " ").trim();
    }

    static Set<String> buildAllowedStatuteKeys(List<DocumentPanelItem> statuteHits) {
        Set<String> keys = new HashSet<>();
        if (statuteHits == null) {
            return keys;
        }
        for (DocumentPanelItem s : statuteHits) {
            if (s == null || !StringUtils.hasText(s.getName())) {
                continue;
            }
            String name = s.getName().trim();
            keys.add(normKey(name, null));
            if (StringUtils.hasText(s.getArticleNo())) {
                keys.add(normKey(name, s.getArticleNo()));
            }
        }
        return keys;
    }

    static boolean statuteAllowed(String cite, Set<String> allowedKeys) {
        if (!StringUtils.hasText(cite) || allowedKeys == null || allowedKeys.isEmpty()) {
            return false;
        }
        int a = cite.indexOf('《');
        int b = cite.indexOf('》');
        if (a < 0 || b <= a) {
            return false;
        }
        String name = cite.substring(a + 1, b).trim();
        String article = cite.substring(b + 1).replace("第", "").replace("条", "").trim();
        if (allowedKeys.contains(normKey(name, article)) || allowedKeys.contains(normKey(name, null))) {
            return true;
        }
        for (String k : allowedKeys) {
            if (k.startsWith(name) || name.contains(k.split("#")[0])) {
                if (k.contains("#") && article.length() > 0) {
                    String art = k.substring(k.indexOf('#') + 1);
                    if (article.contains(art) || art.contains(article)) {
                        return true;
                    }
                } else if (!k.contains("#")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String normKey(String name, String article) {
        String n = name == null ? "" : name.trim();
        if (!StringUtils.hasText(article)) {
            return n;
        }
        String a = article.replaceAll("[第条条款项\\s]", "");
        return n + "#" + a;
    }

    /** 剥离未允许的案号 */
    String stripUnverifiedCaseNos(String text, Set<String> allowed) {
        // 空文本
        if (!StringUtils.hasText(text)) {
            // 原样
            return text;
        }
        // 匹配器
        Matcher matcher = CASE_NO.matcher(text);
        // 缓冲
        StringBuffer sb = new StringBuffer();
        // 逐个替换
        while (matcher.find()) {
            // 命中文本
            String hit = matcher.group();
            // 是否允许
            boolean ok = allowed != null && allowed.contains(hit);
            // 替换内容
            String repl = ok ? hit : "（引用未核验已删除）";
            // 追加
            matcher.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        // 收尾
        matcher.appendTail(sb);
        // 返回
        return sb.toString();
    }
}
