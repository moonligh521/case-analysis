package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import org.springframework.util.StringUtils;

/**
 * P07 展示层：去掉废止/征求意见稿、同条去重（不改三方检索，只筛展示）。
 */
public final class LawApplyHitFilter {

    private LawApplyHitFilter() {}

    public static List<DocumentPanelItem> filterStatutes(List<DocumentPanelItem> in) {
        if (in == null || in.isEmpty()) {
            return List.of();
        }
        Map<String, DocumentPanelItem> dedup = new LinkedHashMap<>();
        for (DocumentPanelItem s : in) {
            if (s == null || !StringUtils.hasText(s.getName())) {
                continue;
            }
            if (isWeakOrInvalid(s.getEffectiveness(), s.getName())) {
                continue;
            }
            String key = normalizeKey(s.getName(), s.getArticleNo());
            dedup.putIfAbsent(key, s);
        }
        return new ArrayList<>(dedup.values());
    }

    public static List<DocumentPanelItem> filterCases(List<DocumentPanelItem> in) {
        return filterCases(in, "", List.of());
    }

    /** P06/P07 不只校验“可引用”，还必须与当前争点至少共享一个有效实体/法律问题词。 */
    public static List<DocumentPanelItem> filterCases(List<DocumentPanelItem> in, String caseContext, List<String> issues) {
        if (in == null || in.isEmpty()) {
            return List.of();
        }
        Map<String, DocumentPanelItem> dedup = new LinkedHashMap<>();
        for (DocumentPanelItem c : in) {
            if (c == null) {
                continue;
            }
            // 预测/法律意见只能引用可审计案例；无案号、法院、日期或裁判摘要的条目仅能当检索线索。
            if (!StringUtils.hasText(c.getCaseNo()) || !StringUtils.hasText(c.getCourt())
                    || (!StringUtils.hasText(c.getDecisionDate()) && !StringUtils.hasText(c.getIssueDate()))
                    || (!StringUtils.hasText(c.getSummary()) && !StringUtils.hasText(c.getCourtOpinion())
                            && !StringUtils.hasText(c.getCaseOverview()))) {
                continue;
            }
            String key = StringUtils.hasText(c.getCaseNo())
                    ? c.getCaseNo().trim()
                    : (c.getTitle() == null ? "" : c.getTitle().trim());
            if (!StringUtils.hasText(key)) {
                continue;
            }
            if (relevance(c, caseContext, issues) > 0) dedup.putIfAbsent(key, c);
        }
        return new ArrayList<>(dedup.values());
    }

    /** 买卖/采购等非建设工程合同，排除地方规范和工程专属规则，避免“验收”关键词污染。 */
    public static List<DocumentPanelItem> filterStatutesForContract(List<DocumentPanelItem> in, String caseText) {
        List<DocumentPanelItem> base = filterStatutes(in);
        String text = caseText == null ? "" : caseText;
        boolean construction = text.contains("建设工程") || text.contains("施工合同") || text.contains("承包人") || text.contains("发包人");
        List<DocumentPanelItem> out = new ArrayList<>();
        for (DocumentPanelItem item : base) {
            String name = item.getName() == null ? "" : item.getName();
            String article = item.getArticleNo() == null ? "" : item.getArticleNo();
            String effectiveness = item.getEffectiveness() == null ? "" : item.getEffectiveness();
            if (isLocalRegulation(effectiveness) && !construction) {
                continue;
            }
            if (!construction && (name.contains("建设工程") || name.contains("工程价款") || name.contains("质量保证金")
                    || name.contains("商品房") || name.contains("房地产")
                    || isCivilCode799(name, article))) {
                continue;
            }
            out.add(item);
        }
        return out;
    }

    static boolean isCivilCode799(String name, String articleNo) {
        String n = name == null ? "" : name;
        String a = articleNo == null ? "" : articleNo.replaceAll("\\s+", "");
        boolean civilCode = n.contains("民法典");
        return civilCode && (a.contains("799") || a.contains("第七百九十九") || n.contains("第七百九十九条") || n.contains("799条"));
    }

    static boolean isLocalRegulation(String effectiveness) {
        if (!StringUtils.hasText(effectiveness)) {
            return false;
        }
        return effectiveness.contains("地方");
    }

    public static List<DocumentPanelItem> filterStatutesForIssues(List<DocumentPanelItem> in, String context, List<String> issues) {
        List<DocumentPanelItem> base = filterStatutes(in);
        List<DocumentPanelItem> out = new ArrayList<>();
        for (DocumentPanelItem item : base) if (relevance(item, context, issues) > 0) out.add(item);
        // 法条检索宁可降级到准入结果，不能因分词不全把全部法源清空。
        return out.isEmpty() ? base : out;
    }

    /**
     * P07 的法律适用门禁。语义命中的法规级记录只能继续参加补检，不能作为
     * 已适用法条展示或供模型引用；必须同时具备法规名、主条号和可读正文。
     */
    public static List<DocumentPanelItem> filterVerifiedStatutes(List<DocumentPanelItem> in) {
        List<DocumentPanelItem> out = new ArrayList<>();
        for (DocumentPanelItem item : filterStatutes(in)) {
            if (item == null
                    || !StringUtils.hasText(item.getName())
                    || !StringUtils.hasText(item.getArticleNo())
                    || !StringUtils.hasText(item.getContent())
                    || item.getContent().trim().length() < 40
                    || Boolean.TRUE.equals(item.getHistoricalCandidate())) {
                continue;
            }
            out.add(item);
        }
        return out;
    }

    private static int relevance(DocumentPanelItem item, String context, List<String> issues) {
        Set<String> tokens = tokens(context, issues);
        if (tokens.isEmpty()) return 1;
        String haystack = ((item.getName() == null ? "" : item.getName()) + " "
                + (item.getTitle() == null ? "" : item.getTitle()) + " "
                + (item.getSummary() == null ? "" : item.getSummary()) + " "
                + (item.getCourtOpinion() == null ? "" : item.getCourtOpinion()) + " "
                + (item.getCaseOverview() == null ? "" : item.getCaseOverview())).replaceAll("\\s+", "");
        int score = 0;
        for (String token : tokens) if (haystack.contains(token)) score++;
        return score;
    }

    private static Set<String> tokens(String context, List<String> issues) {
        String all = (context == null ? "" : context) + " " + (issues == null ? "" : String.join(" ", issues));
        String[] dictionary = {"合同", "买卖", "采购", "付款", "价款", "验收", "交付", "质量", "违约", "解除", "利息",
                "侵权", "交通事故", "人身损害", "医疗", "伤残", "因果", "过错", "赔偿", "产品责任", "环境污染"};
        Set<String> out = new LinkedHashSet<>();
        for (String token : dictionary) if (all.contains(token)) out.add(token);
        return out;
    }

    static boolean isWeakOrInvalid(String effectiveness, String name) {
        String e = effectiveness == null ? "" : effectiveness.toLowerCase(Locale.ROOT);
        String n = name == null ? "" : name;
        if (e.contains("废止") || e.contains("失效") || e.contains("已失效")) {
            return true;
        }
        if (e.contains("征求意见") || n.contains("征求意见稿") || n.contains("修订草案")) {
            return true;
        }
        // 地方典型案例、行业操作指引可供内部检索参考，但不能作为 P07 的裁判依据展示。
        if (n.contains("操作指引") || n.contains("典型案例") || n.contains("指导意见")
                || n.contains("高院发布")) {
            return true;
        }
        return false;
    }

    private static String normalizeKey(String name, String articleNo) {
        return (name == null ? "" : name.trim())
                + "|"
                + (articleNo == null ? "" : articleNo.trim());
    }
}
