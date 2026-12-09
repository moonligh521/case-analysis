package com.moonligh.caseanalysis.infra.causecatalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 基于案情证据从案由库中确定性选择最匹配案由，避免 Agent 误选同级兄弟案由。
 */
@Service
public class CaseCauseSelector {

    /** 自动纠偏可选的最大案由层级（不含更细 4 级叶子） */
    public static final int MAX_AUTO_CAUSE_LEVEL = 3;

    /** 通用词，不参与证据匹配加分 */
    private static final Set<String> STOP = Set.of(
            "合同", "纠纷", "争议", "权属", "侵权", "损害", "赔偿", "确认", "给付");

    private static final int MIN_MATCH_CHARS = 3;

    /** 进入候选所需的最低分（包级可见，供 {@link CauseFamilyGuard} 判断 agentPick 是否有证据支撑）。 */
    static final double MIN_SCORE = 35.0;

    /** 别名命中的基础分。别名是人工标注的等价表述，单个命中即视为有效证据。 */
    private static final double ALIAS_HIT_BASE = 24.0;

    private final ObjectProvider<CaseCauseCatalog> catalogProvider;
    private final CauseAliasCatalog aliasCatalog;

    public CaseCauseSelector(ObjectProvider<CaseCauseCatalog> catalogProvider) {
        this(catalogProvider, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CaseCauseSelector(
            ObjectProvider<CaseCauseCatalog> catalogProvider, CauseAliasCatalog aliasCatalog) {
        this.catalogProvider = catalogProvider;
        this.aliasCatalog = aliasCatalog;
    }

    /**
     * 按证据文本选出最佳案由；无足够证据命中时返回 empty。
     */
    public Optional<CaseCauseMatch> selectBest(String evidenceText) {
        CaseCauseCatalog catalog = catalogProvider.getIfAvailable();
        if (catalog == null) {
            return Optional.empty();
        }
        String evidence = prepareEvidence(evidenceText);
        if (!StringUtils.hasText(evidence) || evidence.length() < 4) {
            return Optional.empty();
        }

        CaseCauseMatch best = null;
        for (CaseCauseEntry e : catalog.all()) {
            double score = score(e, evidence);
            if (score < MIN_SCORE) {
                continue;
            }
            if (best == null
                    || score > best.score() + 1e-6
                    || (Math.abs(score - best.score()) < 1e-6 && prefer(e, best.entry()))) {
                best = new CaseCauseMatch(e, score, "evidence");
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        CaseCauseEntry capped = capToMaxAutoLevel(best.entry(), catalog);
        if (capped == null) {
            return Optional.empty();
        }
        if (capped.id() == best.entry().id()) {
            return Optional.of(best);
        }
        return Optional.of(new CaseCauseMatch(capped, best.score(), "evidence"));
    }

    /**
     * 自动纠偏落库不超过 {@link #MAX_AUTO_CAUSE_LEVEL}：若命中更细叶子，沿 parentId 回退。
     */
    public static CaseCauseEntry capToMaxAutoLevel(CaseCauseEntry entry, CaseCauseCatalog catalog) {
        if (entry == null) {
            return null;
        }
        if (entry.levelNo() <= MAX_AUTO_CAUSE_LEVEL) {
            return entry;
        }
        if (catalog == null) {
            return null;
        }
        CaseCauseEntry cur = entry;
        int guard = 0;
        while (cur != null && cur.levelNo() > MAX_AUTO_CAUSE_LEVEL && guard++ < 16) {
            if (cur.parentId() == null) {
                return null;
            }
            cur = catalog.findById(cur.parentId()).orElse(null);
        }
        if (cur == null || cur.levelNo() > MAX_AUTO_CAUSE_LEVEL) {
            return null;
        }
        return cur;
    }

    /**
     * Agent 候选通过一致性则保留；否则用证据最优；selectBest 为空时返回原候选。
     * <p>若 {@code agentPick} 未通过一致性且 {@link #selectBest} 为空，本方法会把原候选（可能不一致）原样返回。
     * 闸门不得调用 {@code resolve}；必须自行走 一致性 → selectBest → 父链 → UNMATCHED。
     * 该回退返回值按方案不得改为 empty/null。
     */
    public CaseCauseEntry resolve(CaseCauseEntry agentPick, String evidenceText) {
        if (agentPick != null
                && agentPick.levelNo() <= MAX_AUTO_CAUSE_LEVEL
                && passesConsistency(agentPick, evidenceText)) {
            return agentPick;
        }
        Optional<CaseCauseMatch> evidenceBest = selectBest(evidenceText);
        if (evidenceBest.isPresent()) {
            return evidenceBest.get().entry();
        }
        return agentPick;
    }

    /** 对单条案由打分（供测试/检索排序复用） */
    public double score(CaseCauseEntry e, String evidenceNormalized) {
        String evidence = prepareEvidence(evidenceNormalized);
        if (!passesPrepared(e, evidence)) {
            return 0;
        }
        String name = e.name() == null ? "" : e.name().trim();
        if (!StringUtils.hasText(name)) {
            return 0;
        }
        String core = stripSuffix(name);

        int longest = longestContainedRun(core, evidence);
        List<String> tokens = distinctiveTokens(core);
        int hitChars = 0;
        int missChars = 0;
        int hitCount = 0;
        for (String t : tokens) {
            if (evidence.contains(t)) {
                hitChars += t.length();
                hitCount++;
            } else if (partialHit(t, evidence)) {
                // 特征词部分命中（如「试用买卖」仅命中买卖）弱加分、不重罚
                hitChars += Math.min(2, t.length());
            } else {
                missChars += t.length();
            }
        }
        // 别名计入 hitChars/hitCount；与下方别名加分叠加是有意的，不要删掉其中一项。
        int aliasHitCount = 0;
        for (String a : aliasesOf(e)) {
            String an = normalize(a);
            if (an.length() >= 2 && evidence.contains(an)) {
                hitChars += an.length();
                hitCount++;
                aliasHitCount++;
            }
        }

        // 别名命中单独构成有效证据：2 字别名（采购/货款/借款/欠条）的 hitChars 恒为 2，
        // 若与案由名的字面连续命中共用 MIN_MATCH_CHARS 门槛，全部 2 字别名将永远被判 0 分。
        if (longest < MIN_MATCH_CHARS && hitChars < MIN_MATCH_CHARS && aliasHitCount == 0) {
            return 0;
        }

        double score = 0;
        // 越长的连续命中越可信（「分期付款」优于「买卖」）
        score += longest * 10.0;
        // 覆盖度
        if (core.length() > 0) {
            score += (longest * 50.0) / core.length();
        }
        // 特征词命中
        score += hitChars * 8.0 + hitCount * 6.0;
        // 案由中有证据未出现的特征词 → 惩罚（凭样品未出现则重罚）；
        // 但特征词未字面出现而等价表述命中时不应重罚（事实写「采购」而案由名为「买卖」）
        score -= missChars * (aliasHitCount > 0 ? 6.0 : 12.0);
        // 叶子 / 更深层级优先
        if (e.leaf()) {
            score += 8.0;
        }
        score += Math.min(4, e.levelNo());

        // 全名或去后缀名直接出现在证据中
        String nameNorm = normalize(name);
        String coreNorm = normalize(core);
        if (evidence.contains(nameNorm) || evidence.contains(coreNorm)) {
            score += 40.0 + core.length();
        }
        // 别名加分。与上方 hitChars 循环叠加，使单个别名命中（如仅「采购」）即可过 MIN_SCORE 35，
        // 量级对齐「案由名直接出现」的 40 + core.length()。
        for (String a : aliasesOf(e)) {
            String an = normalize(a);
            if (an.length() >= 2 && evidence.contains(an)) {
                score += ALIAS_HIT_BASE + an.length() * 8.0;
            }
        }
        return score;
    }

    /** 特征词是否与证据有 ≥2 字重叠 */
    private static boolean partialHit(String token, String evidence) {
        if (token.length() < 2) {
            return false;
        }
        for (int len = token.length() - 1; len >= 2; len--) {
            for (int i = 0; i + len <= token.length(); i++) {
                String sub = token.substring(i, i + len);
                if (!STOP.contains(sub) && evidence.contains(sub)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean prefer(CaseCauseEntry a, CaseCauseEntry b) {
        if (a.leaf() != b.leaf()) {
            return a.leaf();
        }
        if (a.levelNo() != b.levelNo()) {
            return a.levelNo() > b.levelNo();
        }
        int al = a.name() == null ? 0 : a.name().length();
        int bl = b.name() == null ? 0 : b.name().length();
        return al > bl;
    }

    /** 最长被证据包含的连续子串长度（跳过纯停用词结果） */
    static int longestContainedRun(String core, String evidence) {
        if (!StringUtils.hasText(core) || !StringUtils.hasText(evidence)) {
            return 0;
        }
        String c = normalize(core);
        String e = evidence;
        int best = 0;
        int n = c.length();
        for (int len = n; len >= MIN_MATCH_CHARS; len--) {
            for (int i = 0; i + len <= n; i++) {
                String sub = c.substring(i, i + len);
                if (isMostlyStop(sub)) {
                    continue;
                }
                if (e.contains(sub)) {
                    return len;
                }
            }
        }
        // 再试 2 字特征（如「借贷」）
        for (int i = 0; i + 2 <= n; i++) {
            String sub = c.substring(i, i + 2);
            if (STOP.contains(sub)) {
                continue;
            }
            if (e.contains(sub)) {
                best = Math.max(best, 2);
            }
        }
        return best;
    }

    static List<String> distinctiveTokens(String core) {
        String norm = normalize(stripSuffix(core));
        if (!StringUtils.hasText(norm)) {
            return List.of();
        }
        List<String> preferred = List.of(
                "分期付款",
                "凭样品",
                "所有权保留",
                "信息网络",
                "民间借贷",
                "金融借款",
                "房屋买卖",
                "商品房预售",
                "商品房销售",
                "融资租赁",
                "建设工程",
                "劳动争议",
                "交通事故",
                "物业服务",
                "租赁合同",
                "国际货物",
                "招标投标",
                "试用买卖",
                "农村房屋",
                "不当得利",
                "无因管理");
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String working = norm;
        // 先抠出已知特征词，避免「分期付款买卖」被当成不可拆长词
        for (String p : preferred) {
            String pn = normalize(p);
            if (working.contains(pn)) {
                out.add(pn);
                working = working.replace(pn, " ");
            }
        }
        for (String stop : STOP) {
            working = working.replace(stop, " ");
        }
        for (String part : working.split("\\s+")) {
            if (part.length() >= 2 && !STOP.contains(part)) {
                out.add(part);
            }
        }
        List<String> list = new ArrayList<>(out);
        list.sort(Comparator.comparingInt(String::length).reversed());
        List<String> pruned = new ArrayList<>();
        for (String t : list) {
            boolean covered = false;
            for (String longer : pruned) {
                if (longer.contains(t)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) {
                pruned.add(t);
            }
        }
        return pruned;
    }

    private static boolean isMostlyStop(String sub) {
        String s = normalize(sub);
        if (STOP.contains(s)) {
            return true;
        }
        // 「合同纠纷」之类
        String t = s;
        for (String stop : STOP) {
            t = t.replace(stop, "");
        }
        return t.length() < MIN_MATCH_CHARS;
    }

    static String stripSuffix(String name) {
        String n = name == null ? "" : name.trim();
        if (n.endsWith("纠纷")) {
            n = n.substring(0, n.length() - 2);
        }
        return n;
    }

    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("《", "")
                .replace("》", "")
                .replace(" ", "")
                .replace("　", "")
                .replace("\n", "")
                .replace("\r", "")
                .replace("、", "")
                .replace("，", "")
                .replace(",", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    /** 拼证据文本 */
    public static String buildEvidence(String summary, List<String> facts, List<String> claims, String causeHint) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(summary)) {
            sb.append(summary).append('\n');
        }
        if (facts != null) {
            for (String f : facts) {
                if (StringUtils.hasText(f)) {
                    sb.append(f).append('\n');
                }
            }
        }
        // claims 故意忽略：诉请中的诉讼成本不得参与选案由
        if (StringUtils.hasText(causeHint)) {
            sb.append(causeHint);
        }
        return sb.toString();
    }

    public static String prepareEvidence(String raw) {
        return CauseLitigationNoise.strip(normalize(raw));
    }

    public boolean passesConsistency(CaseCauseEntry e, String evidenceRaw) {
        return passesPrepared(e, prepareEvidence(evidenceRaw));
    }

    private boolean passesPrepared(CaseCauseEntry e, String evidence) {
        if (e == null || !StringUtils.hasText(evidence)) {
            return false;
        }
        String core = stripSuffix(e.name() == null ? "" : e.name().trim());
        List<String> tokens = distinctiveTokens(core);
        List<String> aliases = aliasesOf(e);
        boolean hit = false;
        for (String t : tokens) {
            if (evidence.contains(t)) {
                hit = true;
                break;
            }
        }
        if (!hit) {
            for (String a : aliases) {
                String an = normalize(a);
                if (an.length() >= 2 && evidence.contains(an)) {
                    hit = true;
                    break;
                }
            }
        }
        if (!hit && tokens.isEmpty() && aliases.isEmpty()) {
            return evidence.contains(normalize(core));
        }
        return hit;
    }

    private List<String> aliasesOf(CaseCauseEntry e) {
        if (aliasCatalog == null) {
            return List.of();
        }
        return aliasCatalog.aliasesFor(e, catalogProvider.getIfAvailable());
    }
}
