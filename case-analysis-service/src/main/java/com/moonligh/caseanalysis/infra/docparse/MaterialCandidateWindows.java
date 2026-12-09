package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 按材料类型从确认稿页中选出送入模型的候选窗，避免全文分块扫读。
 */
final class MaterialCandidateWindows {

    private static final Pattern SPEC_NOISE = Pattern.compile(
            "技术参数|规格型号|尺寸|材质|LED|模组|展览模型|产品说明书|设备清单明细");

    private MaterialCandidateWindows() {}

    record Window(String text, String pageRange, Set<Theme> themes, int score) {}

    record Selection(List<Window> windows, boolean truncated, Set<Theme> coveredThemes, Set<Theme> missingThemes) {}

    private record ScoredPage(ConfirmedMaterialPages.PageUnit page, int score, Set<Theme> themes) {}

    enum Theme {
        PARTIES("主体"),
        AMOUNT("价款"),
        PAYMENT("付款"),
        DELIVERY("交付"),
        ACCEPTANCE("验收"),
        WARRANTY("质保"),
        BREACH("违约争议"),
        SIGNATURE("签章");

        private final String label;

        Theme(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    static Selection select(
            String confirmedText,
            MaterialTypeRouter.MaterialType type,
            int maxChars,
            int maxWindows,
            int minChars) {
        List<ConfirmedMaterialPages.PageUnit> pages = ConfirmedMaterialPages.split(confirmedText);
        if (pages.isEmpty()) {
            return new Selection(List.of(), false, Set.of(), requiredThemes(type));
        }
        int budget = Math.max(4000, maxChars);
        int windowsCap = Math.max(1, maxWindows);
        List<ScoredPage> scored = new ArrayList<>();
        for (ConfirmedMaterialPages.PageUnit page : pages) {
            Set<Theme> themes = detectThemes(page.text(), type);
            int score = PageImportanceScorer.scoreText(page.text(), minChars);
            score += themes.size() * 8;
            if (isMostlySpecNoise(page.text()) && themes.isEmpty()) {
                score -= 30;
            }
            // 首页/尾页略加权
            if (page.pageNo() == 1 || page.pageNo() == pages.get(pages.size() - 1).pageNo()) {
                score += 6;
            }
            scored.add(new ScoredPage(page, Math.max(0, score), themes));
        }
        Set<Theme> required = requiredThemes(type);
        Set<Theme> covered = EnumSet.noneOf(Theme.class);
        LinkedHashSet<Integer> picked = new LinkedHashSet<>();

        // 先为每个必提主题各保一页
        for (Theme theme : required) {
            ScoredPage best = scored.stream()
                    .filter(s -> s.themes().contains(theme))
                    .filter(s -> !picked.contains(s.page().pageNo()))
                    .max(Comparator.comparingInt(ScoredPage::score))
                    .orElse(null);
            if (best != null) {
                picked.add(best.page().pageNo());
                covered.addAll(best.themes());
            }
        }
        // 合同：价款/付款仍缺时，强制补含金额或付款词的最高分页（可突破纯规格降权一次）
        if (type == MaterialTypeRouter.MaterialType.CONTRACT) {
            forceMoneyThemePages(scored, picked, covered, required);
        }
        // 再按分数补页，直到字符/窗数预算
        int pageCap = Math.max(windowsCap * 2, windowsCap + required.size());
        scored.stream()
                .sorted(Comparator.comparingInt(ScoredPage::score).reversed())
                .forEach(s -> {
                    if (picked.size() >= pageCap) {
                        return;
                    }
                    if (picked.contains(s.page().pageNo())) {
                        return;
                    }
                    if (isMostlySpecNoise(s.page().text()) && s.themes().isEmpty()) {
                        return;
                    }
                    picked.add(s.page().pageNo());
                    covered.addAll(s.themes());
                });

        List<ConfirmedMaterialPages.PageUnit> ordered = new ArrayList<>();
        for (ConfirmedMaterialPages.PageUnit page : pages) {
            if (picked.contains(page.pageNo())) {
                ordered.add(page);
            }
        }
        // 打包前抬升价款/付款/主体页，避免窗数上限只吃到文首一般页而丢掉金额页。
        ordered.sort(Comparator
                .comparingInt((ConfirmedMaterialPages.PageUnit p) -> themePackPriority(p.text(), type))
                .thenComparingInt(ConfirmedMaterialPages.PageUnit::pageNo));
        List<Window> windows = packWindows(ordered, budget, windowsCap, minChars);
        Set<Theme> missing = EnumSet.copyOf(required);
        missing.removeAll(covered);
        boolean truncated = ordered.size() < pages.size() || !missing.isEmpty();
        return new Selection(List.copyOf(windows), truncated, Set.copyOf(covered), Set.copyOf(missing));
    }

    /** 越小越优先进入候选窗。 */
    private static int themePackPriority(String text, MaterialTypeRouter.MaterialType type) {
        Set<Theme> themes = detectThemes(text, type);
        if (themes.contains(Theme.AMOUNT) || themes.contains(Theme.PAYMENT)) {
            return 0;
        }
        if (themes.contains(Theme.PARTIES) || themes.contains(Theme.ACCEPTANCE) || themes.contains(Theme.BREACH)) {
            return 1;
        }
        if (isMostlySpecNoise(text)) {
            return 5;
        }
        return 3;
    }

    /**
     * 价款/付款主题未覆盖时，从全文挑含金额模式的页强制入选。
     */
    private static void forceMoneyThemePages(
            List<ScoredPage> scored,
            LinkedHashSet<Integer> picked,
            Set<Theme> covered,
            Set<Theme> required) {
        boolean needAmount = required.contains(Theme.AMOUNT) && !covered.contains(Theme.AMOUNT);
        boolean needPayment = required.contains(Theme.PAYMENT) && !covered.contains(Theme.PAYMENT);
        if (!needAmount && !needPayment) {
            return;
        }
        Pattern moneyHit = Pattern.compile("¥|￥|价款|付款|支付|分期|[0-9]{1,3}(?:,[0-9]{3})+\\.?[0-9]*\\s*元");
        List<ScoredPage> moneyPages = scored.stream()
                .filter(s -> !picked.contains(s.page().pageNo()))
                .filter(s -> moneyHit.matcher(s.page().text() == null ? "" : s.page().text()).find()
                        || s.themes().contains(Theme.AMOUNT)
                        || s.themes().contains(Theme.PAYMENT))
                .sorted(Comparator.comparingInt(ScoredPage::score).reversed())
                .toList();
        for (ScoredPage s : moneyPages) {
            if (!needAmount && !needPayment) {
                break;
            }
            picked.add(s.page().pageNo());
            covered.addAll(s.themes());
            if (s.themes().contains(Theme.AMOUNT)
                    || moneyHit.matcher(s.page().text()).find()) {
                covered.add(Theme.AMOUNT);
                needAmount = false;
            }
            if (s.themes().contains(Theme.PAYMENT)
                    || Pattern.compile("付款|支付|分期").matcher(s.page().text()).find()) {
                covered.add(Theme.PAYMENT);
                needPayment = false;
            }
        }
    }

    static Set<Theme> requiredThemes(MaterialTypeRouter.MaterialType type) {
        return switch (type) {
            case CONTRACT -> EnumSet.of(
                    Theme.PARTIES, Theme.AMOUNT, Theme.PAYMENT, Theme.ACCEPTANCE, Theme.WARRANTY, Theme.BREACH);
            case ACCEPTANCE -> EnumSet.of(Theme.ACCEPTANCE, Theme.PARTIES);
            case RECONCILIATION -> EnumSet.of(Theme.AMOUNT, Theme.PARTIES, Theme.PAYMENT);
            case OTHER -> EnumSet.of(Theme.PARTIES, Theme.AMOUNT);
        };
    }

    static Set<Theme> detectThemes(String text, MaterialTypeRouter.MaterialType type) {
        String t = text == null ? "" : text;
        EnumSet<Theme> out = EnumSet.noneOf(Theme.class);
        if (Pattern.compile("甲\\s*方|乙\\s*方|甲方|乙方|出卖人|买受人").matcher(t).find()) {
            out.add(Theme.PARTIES);
        }
        if (Pattern.compile("价款|金额|总价|合计|￥|¥|元").matcher(t).find()) {
            out.add(Theme.AMOUNT);
        }
        if (Pattern.compile("付款|支付|分期|预付|尾款|进度款").matcher(t).find()) {
            out.add(Theme.PAYMENT);
        }
        if (Pattern.compile("交付|交货|到货|发货|运输").matcher(t).find()) {
            out.add(Theme.DELIVERY);
        }
        if (Pattern.compile("验收|合格|不合格").matcher(t).find()) {
            out.add(Theme.ACCEPTANCE);
        }
        if (Pattern.compile("质保|保修|质保期").matcher(t).find()) {
            out.add(Theme.WARRANTY);
        }
        if (Pattern.compile("违约|解除|终止|争议|仲裁|诉讼|管辖").matcher(t).find()) {
            out.add(Theme.BREACH);
        }
        if (Pattern.compile("盖章|签字|签章|合同专用章").matcher(t).find()) {
            out.add(Theme.SIGNATURE);
        }
        if (type == MaterialTypeRouter.MaterialType.ACCEPTANCE) {
            out.add(Theme.ACCEPTANCE);
        }
        return out;
    }

    private static boolean isMostlySpecNoise(String text) {
        if (!StringUtils.hasText(text)) {
            return true;
        }
        String t = text.toLowerCase(Locale.ROOT);
        int hits = 0;
        if (SPEC_NOISE.matcher(text).find()) {
            hits += 2;
        }
        if (t.contains("mm") || t.contains("kg") || t.contains("功率")) {
            hits++;
        }
        boolean hasLegal = Pattern.compile("价款|付款|验收|质保|违约|甲方|乙方").matcher(text).find();
        return hits >= 2 && !hasLegal;
    }

    private static List<Window> packWindows(
            List<ConfirmedMaterialPages.PageUnit> pages, int budget, int maxWindows, int minChars) {
        if (pages.isEmpty()) {
            return List.of();
        }
        List<Window> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        List<Integer> curPages = new ArrayList<>();
        EnumSet<Theme> curThemes = EnumSet.noneOf(Theme.class);
        int curScore = 0;
        // 单窗宜小：大窗在 qwen3.8-max 上常 >60s；优先 2 页 / ≤2800 字。
        int perWindow = Math.min(2800, Math.max(1600, budget / Math.max(1, maxWindows)));
        int maxPagesPerWindow = 2;
        for (ConfirmedMaterialPages.PageUnit page : pages) {
            if (out.size() >= maxWindows) {
                break;
            }
            boolean overflow = cur.length() > 0
                    && (curPages.size() >= maxPagesPerWindow
                            || cur.length() + page.text().length() + 1 > perWindow
                            || cur.length() + page.text().length() > budget);
            if (overflow) {
                out.add(toWindow(cur, curPages, curThemes, curScore));
                cur = new StringBuilder();
                curPages = new ArrayList<>();
                curThemes = EnumSet.noneOf(Theme.class);
                curScore = 0;
                if (out.size() >= maxWindows) {
                    break;
                }
            }
            if (cur.length() > 0) {
                cur.append('\n');
            }
            cur.append(page.text());
            curPages.add(page.pageNo());
            Set<Theme> themes = detectThemes(page.text(), MaterialTypeRouter.MaterialType.CONTRACT);
            curThemes.addAll(themes);
            curScore += PageImportanceScorer.scoreText(page.text(), minChars);
        }
        if (cur.length() > 0 && out.size() < maxWindows) {
            out.add(toWindow(cur, curPages, curThemes, curScore));
        }
        // 若仍超总预算，裁掉末窗
        int used = 0;
        List<Window> capped = new ArrayList<>();
        for (Window w : out) {
            if (used >= budget) {
                break;
            }
            if (used + w.text().length() <= budget || capped.isEmpty()) {
                capped.add(w);
                used += w.text().length();
            }
        }
        return capped;
    }

    private static Window toWindow(StringBuilder body, List<Integer> pages, Set<Theme> themes, int score) {
        String range;
        if (pages.isEmpty()) {
            range = "原文所示页码范围";
        } else if (pages.size() == 1) {
            range = "第" + pages.get(0) + "页";
        } else {
            range = "第" + pages.get(0) + "-" + pages.get(pages.size() - 1) + "页";
        }
        return new Window(body.toString(), range, Set.copyOf(themes), score);
    }
}
