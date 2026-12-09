package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * P04 争议焦点质量门禁：最少条数、禁止过宽总标题、去重叠派生条、抗辩有则单列。
 */
public final class DisputeQualityGate {

    public static final int MIN_DISPUTES = 3;

    private static final Pattern BROAD_TITLE = Pattern.compile(
            "(合同款|货款|工程款)?(支付|付款)(条件|义务)?是否(成就|成立|履行)|付款义务是否成立|合同款支付条件是否成就");

    /** 「质保届满对付款的影响」类派生总括 */
    private static final Pattern DERIVATIVE_TITLE = Pattern.compile(
            ".*(对付款的影响|届满对付款|付款影响|支付影响).*");

    private static final Pattern DEFENSE_SEED = Pattern.compile(
            "项目方未|未支付|背对背|业主未付|上游未付|拒付|抗辩|收到.{0,8}款项后");

    private static final Pattern DEFENSE_TITLE = Pattern.compile("抗辩|项目方|背对|对抗|业主未付|上游未付|拒付");

    private static final String[][] SEED_TEMPLATES = {
        {"验收", "到货/竣工验收是否完成及是否触发相应期款？"},
        {"付款", "约定付款节点（期次/比例）条件是否已满足？"},
        {"质保", "质保期满后质保金/尾款请求是否成立？"},
        {"抗辩", "「项目方未付款」等抗辩能否对抗付款请求？"},
        {"冲突", "项目名称/文件冲突是否影响合同履行同一性认定？"},
        {"违约", "迟延履行或违约条款是否支持相应请求？"}
    };

    private DisputeQualityGate() {}

    public record Result(List<CaseDisputeItem> disputes, boolean needsRetry) {}

    /** 评估是否需重试；不修改入参列表内容（可返回同一引用）。 */
    public static Result enforce(List<CaseDisputeItem> in, List<String> factSeeds) {
        List<CaseDisputeItem> list = in == null ? List.of() : List.copyOf(in);
        boolean thin = list.size() < MIN_DISPUTES;
        boolean broadOnly = list.size() <= 2 && list.stream().anyMatch(d -> isOverlyBroadTitle(titleOf(d)));
        boolean hasDerivative = list.stream().anyMatch(d -> isDerivativeTitle(titleOf(d)));
        boolean missingDefense = needsDefenseFocus(factSeeds) && !hasDefenseTitle(list);
        return new Result(list, thin || broadOnly || hasDerivative || missingDefense);
    }

    /**
     * 结构精炼：去派生/过宽/近重叠，补抗辩，再 pad 到最少条数。
     */
    public static List<CaseDisputeItem> structuralRefine(List<CaseDisputeItem> in, List<String> factSeeds) {
        List<CaseDisputeItem> out = new ArrayList<>();
        Set<String> titles = new LinkedHashSet<>();
        if (in != null) {
            for (CaseDisputeItem d : in) {
                if (d == null || !StringUtils.hasText(d.getTitle())) {
                    continue;
                }
                if (isDerivativeTitle(d.getTitle()) || isOverlyBroadTitle(d.getTitle())) {
                    continue;
                }
                if (isNearDuplicate(d.getTitle(), titles)) {
                    continue;
                }
                out.add(copyLite(d));
                titles.add(normalizeTitle(d.getTitle()));
            }
        }
        if (needsDefenseFocus(factSeeds) && !hasDefenseTitle(out)) {
            String title = SEED_TEMPLATES[3][1];
            if (!titles.contains(normalizeTitle(title))) {
                out.add(seedItem(title, pickFactBasis(factSeeds, "抗辩")));
                titles.add(normalizeTitle(title));
            }
        }
        if (out.size() < MIN_DISPUTES) {
            out = padFromSeeds(out, factSeeds);
        }
        return DisputeOutputGuard.guardP04(out);
    }

    public static boolean isDerivativeTitle(String title) {
        if (!StringUtils.hasText(title)) {
            return false;
        }
        String t = title.trim().replaceAll("[？?。．\\s]", "");
        return DERIVATIVE_TITLE.matcher(t).matches();
    }

    public static boolean isOverlyBroadTitle(String title) {
        if (!StringUtils.hasText(title)) {
            return false;
        }
        String t = title.trim().replaceAll("[？?。．\\s]", "");
        if (containsObjectHint(t)) {
            return false;
        }
        if (t.length() <= 18 && BROAD_TITLE.matcher(t).find()) {
            return true;
        }
        String lower = t.toLowerCase(Locale.ROOT);
        return lower.contains("支付条件是否成就")
                || lower.contains("付款条件是否成就")
                || lower.contains("付款义务是否成立");
    }

    static boolean needsDefenseFocus(List<String> factSeeds) {
        if (factSeeds == null || factSeeds.isEmpty()) {
            return false;
        }
        for (String s : factSeeds) {
            if (s != null && DEFENSE_SEED.matcher(s).find()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasDefenseTitle(List<CaseDisputeItem> list) {
        if (list == null) {
            return false;
        }
        for (CaseDisputeItem d : list) {
            String t = titleOf(d);
            if (t != null && DEFENSE_TITLE.matcher(t).find()) {
                return true;
            }
        }
        return false;
    }

    /** 标题近重叠：规范化后包含关系或共享 ≥3 个争点词 */
    static boolean isNearDuplicate(String title, Set<String> existingNormalized) {
        String n = normalizeTitle(title);
        if (!StringUtils.hasText(n)) {
            return true;
        }
        for (String e : existingNormalized) {
            if (e.equals(n) || (e.length() >= 6 && n.length() >= 6 && (e.contains(n) || n.contains(e)))) {
                return true;
            }
            if (sharedFocusTokens(e, n) >= 3) {
                return true;
            }
        }
        return false;
    }

    private static int sharedFocusTokens(String a, String b) {
        String[] keys = {"验收", "质保", "付款", "支付", "抗辩", "违约", "尾款", "节点", "竣工", "到货"};
        int n = 0;
        for (String k : keys) {
            if (a.contains(k) && b.contains(k)) {
                n++;
            }
        }
        return n;
    }

    private static boolean containsObjectHint(String t) {
        return t.contains("验收")
                || t.contains("质保")
                || t.contains("抗辩")
                || t.contains("一期")
                || t.contains("二期")
                || t.contains("三期")
                || t.contains("四期")
                || t.contains("尾款")
                || t.contains("进度款")
                || t.contains("第");
    }

    /**
     * 从事实种子规则补到至少 {@link #MIN_DISPUTES} 条；不编造法条，仅生成 title/retrievalQuery/短 factBasis。
     */
    public static List<CaseDisputeItem> padFromSeeds(List<CaseDisputeItem> in, List<String> factSeeds) {
        List<CaseDisputeItem> out = new ArrayList<>();
        Set<String> titles = new LinkedHashSet<>();
        if (in != null) {
            for (CaseDisputeItem d : in) {
                if (d == null || !StringUtils.hasText(d.getTitle())) {
                    continue;
                }
                if (in.size() <= 2 && isOverlyBroadTitle(d.getTitle())) {
                    continue;
                }
                if (isDerivativeTitle(d.getTitle())) {
                    continue;
                }
                out.add(copyLite(d));
                titles.add(normalizeTitle(d.getTitle()));
            }
        }
        List<String> seeds = factSeeds == null ? List.of() : factSeeds;
        for (String[] tpl : SEED_TEMPLATES) {
            if (out.size() >= MIN_DISPUTES) {
                break;
            }
            String keyword = tpl[0];
            String title = tpl[1];
            if (!seedMentions(seeds, keyword) && !seeds.isEmpty()) {
                continue;
            }
            if (titles.contains(normalizeTitle(title))) {
                continue;
            }
            out.add(seedItem(title, pickFactBasis(seeds, keyword)));
            titles.add(normalizeTitle(title));
        }
        for (String[] tpl : SEED_TEMPLATES) {
            if (out.size() >= MIN_DISPUTES) {
                break;
            }
            String title = tpl[1];
            if (titles.contains(normalizeTitle(title))) {
                continue;
            }
            out.add(seedItem(title, pickFactBasis(seeds, tpl[0])));
            titles.add(normalizeTitle(title));
        }
        return DisputeOutputGuard.guardP04(out);
    }

    private static boolean seedMentions(List<String> seeds, String keyword) {
        for (String s : seeds) {
            if (s != null && s.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static String pickFactBasis(List<String> seeds, String keyword) {
        for (String s : seeds) {
            if (s != null && s.contains(keyword)) {
                return DisputeOutputGuard.truncate(s, DisputeOutputGuard.FACT);
            }
        }
        if (!seeds.isEmpty() && StringUtils.hasText(seeds.get(0))) {
            return DisputeOutputGuard.truncate(seeds.get(0), DisputeOutputGuard.FACT);
        }
        return "根据案情事实要点补全";
    }

    private static CaseDisputeItem seedItem(String title, String factBasis) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId("seed-" + UUID.randomUUID().toString().substring(0, 8));
        d.setTitle(DisputeOutputGuard.truncate(title, DisputeOutputGuard.TITLE));
        d.setFactBasis(factBasis);
        d.setRetrievalQuery(DisputeOutputGuard.truncate(title, DisputeOutputGuard.QUERY));
        d.setDisputeType(guessDisputeType(title));
        d.setElaboration("");
        return d;
    }

    private static CaseDisputeItem copyLite(CaseDisputeItem src) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(src.getId());
        d.setTitle(src.getTitle());
        d.setFactBasis(src.getFactBasis());
        d.setRetrievalQuery(src.getRetrievalQuery());
        d.setDisputeType(
                StringUtils.hasText(src.getDisputeType())
                        ? normalizeDisputeType(src.getDisputeType())
                        : guessDisputeType(src.getTitle()));
        d.setElaboration("");
        return d;
    }

    static String normalizeDisputeType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "LAW";
        }
        String t = raw.trim().toUpperCase(Locale.ROOT);
        if (t.contains("FACT") || t.contains("事实")) {
            return "FACT";
        }
        if (t.contains("PROC") || t.contains("程序")) {
            return "PROCEDURE";
        }
        return "LAW";
    }

    static String guessDisputeType(String title) {
        if (!StringUtils.hasText(title)) {
            return "LAW";
        }
        String t = title;
        if (t.contains("管辖") || t.contains("时效") || t.contains("程序") || t.contains("受理")) {
            return "PROCEDURE";
        }
        if (t.contains("是否发生") || t.contains("是否送达") || t.contains("金额是否") || t.contains("是否签署")
                || t.contains("是否付款") || t.contains("是否验收")) {
            return "FACT";
        }
        return "LAW";
    }

    private static String titleOf(CaseDisputeItem d) {
        return d == null ? null : d.getTitle();
    }

    private static String normalizeTitle(String title) {
        return title == null ? "" : title.trim().replaceAll("[？?。．\\s]", "");
    }
}
