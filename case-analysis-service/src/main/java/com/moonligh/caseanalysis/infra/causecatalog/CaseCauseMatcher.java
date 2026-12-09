package com.moonligh.caseanalysis.infra.causecatalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 将自由文本案由强制映射到案由库正式名称。
 */
@Service
@RequiredArgsConstructor
public class CaseCauseMatcher {

    private static final double MIN_SCORE = 0.55;

    private final ObjectProvider<CaseCauseCatalog> catalogProvider;

    public Optional<CaseCauseMatch> match(String rawCause, List<String> factHints) {
        CaseCauseCatalog catalog = catalogProvider.getIfAvailable();
        if (catalog == null) {
            return Optional.empty();
        }
        String raw = normalize(rawCause);
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        List<CaseCauseEntry> all = catalog.all();
        if (all.isEmpty()) {
            return Optional.empty();
        }

        CaseCauseMatch best = null;
        for (CaseCauseEntry e : all) {
            double score = score(raw, e, factHints);
            if (score < MIN_SCORE) {
                continue;
            }
            if (best == null
                    || score > best.score() + 1e-6
                    || (Math.abs(score - best.score()) < 1e-6 && e.levelNo() > best.entry().levelNo())) {
                best = new CaseCauseMatch(e, score, "scored");
            }
        }
        return Optional.ofNullable(best);
    }

    public CaseCauseEntry requireInCatalog(String rawCause) {
        Optional<CaseCauseMatch> hit = match(rawCause, List.of());
        if (hit.isEmpty() || !hit.get().matched()) {
            throw new IllegalArgumentException("案由必须选自案由库，当前值不在库中：" + rawCause);
        }
        return hit.get().entry();
    }

    private static double score(String raw, CaseCauseEntry e, List<String> factHints) {
        String name = normalize(e.name());
        if (!StringUtils.hasText(name)) {
            return 0;
        }
        if (raw.equals(name)) {
            return 1.0;
        }
        // 去「纠纷」后再比
        String raw2 = stripDisputeSuffix(raw);
        String name2 = stripDisputeSuffix(name);
        if (raw2.equals(name2) && StringUtils.hasText(raw2)) {
            return 0.96;
        }
        if (name.startsWith(raw) || raw.startsWith(name)) {
            return 0.9 + 0.05 * Math.min(name.length(), raw.length()) / Math.max(name.length(), raw.length());
        }
        if (name.contains(raw) || raw.contains(name)) {
            double base = 0.75 + 0.15 * Math.min(name.length(), raw.length()) / (double) Math.max(name.length(), raw.length());
            return boostByFacts(base, e, factHints);
        }
        double sim = similarity(raw2, name2);
        if (sim >= 0.72) {
            return boostByFacts(0.55 + 0.35 * sim, e, factHints);
        }
        return 0;
    }

    private static double boostByFacts(double base, CaseCauseEntry e, List<String> factHints) {
        if (factHints == null || factHints.isEmpty()) {
            return base;
        }
        String blob = String.join(" ", factHints).toLowerCase(Locale.ROOT);
        String name = e.name() == null ? "" : e.name();
        // 子案由关键词命中事实时加分（如「房屋」「车辆」）
        List<String> tokens = meaningfulTokens(name);
        int hit = 0;
        for (String t : tokens) {
            if (blob.contains(t.toLowerCase(Locale.ROOT))) {
                hit++;
            }
        }
        if (hit == 0) {
            return base;
        }
        return Math.min(0.99, base + 0.03 * hit);
    }

    private static List<String> meaningfulTokens(String name) {
        String n = name.replace("纠纷", "").replace("合同", " ").replace("权属", " ");
        String[] parts = n.split("[/、，,\\s]+");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String t = p.trim();
            if (t.length() >= 2) {
                out.add(t);
            }
        }
        return out;
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("《", "")
                .replace("》", "")
                .replace(" ", "")
                .replace("　", "")
                .trim();
    }

    private static String stripDisputeSuffix(String s) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        String v = s;
        if (v.endsWith("纠纷")) {
            v = v.substring(0, v.length() - 2);
        }
        return v;
    }

    /** 简化 Dice 相似 */
    private static double similarity(String a, String b) {
        if (!StringUtils.hasText(a) || !StringUtils.hasText(b)) {
            return 0;
        }
        if (a.equals(b)) {
            return 1;
        }
        int[] aa = a.codePoints().toArray();
        int[] bb = b.codePoints().toArray();
        int inter = 0;
        boolean[] used = new boolean[bb.length];
        for (int x : aa) {
            for (int j = 0; j < bb.length; j++) {
                if (!used[j] && bb[j] == x) {
                    used[j] = true;
                    inter++;
                    break;
                }
            }
        }
        return (2.0 * inter) / (aa.length + bb.length);
    }
}
