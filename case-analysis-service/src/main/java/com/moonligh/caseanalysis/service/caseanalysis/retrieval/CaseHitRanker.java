package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/** MCP 类案命中后确定性重排：案由过滤 + 争点/事实 token 重叠 + 同院/同法官加分 + TopK 配额。 */
@Log4j2
@Component
@RequiredArgsConstructor
public class CaseHitRanker {

    private static final String[] FACT_TOKENS = {
            "价款", "货款", "金额", "验收", "质保", "交付", "欠付", "欠款", "违约", "解除",
            "分期", "合同", "买卖", "供货", "安装", "催款"
    };

    private final PkuLawProperties properties;

    public List<DocumentPanelItem> rerank(
            CaseAnalysisSessionDocument doc, List<DocumentPanelItem> cases, String rankContext) {
        return rerank(doc, cases, rankContext, -1);
    }

    /**
     * @param limit &gt; 0 时按同法官/同院配额截断；否则返回全量排序结果
     */
    public List<DocumentPanelItem> rerank(
            CaseAnalysisSessionDocument doc, List<DocumentPanelItem> cases, String rankContext, int limit) {
        if (!properties.isCaseRerankEnabled() || CollectionUtils.isEmpty(cases)) {
            List<DocumentPanelItem> raw = cases == null ? List.of() : new ArrayList<>(cases);
            return limit > 0 ? truncate(raw, limit) : raw;
        }
        String cause = doc == null || doc.getOrganize() == null ? "" : nullToEmpty(doc.getOrganize().getCauseOfAction());
        String court = doc != null && doc.getSync() != null ? nullToEmpty(doc.getSync().getCourt()) : "";
        String judge = doc != null && doc.getSync() != null ? nullToEmpty(doc.getSync().getJudge()) : "";
        Set<String> queryTokens = tokenize(rankContext);
        addDisputeTokens(doc, queryTokens);

        List<Scored> scored = new ArrayList<>();
        for (DocumentPanelItem item : cases) {
            if (item == null) {
                continue;
            }
            if (properties.isCaseCauseHardFilter()
                    && StringUtils.hasText(cause)
                    && StringUtils.hasText(item.getCauseName())
                    && !causeMatches(cause, item.getCauseName())) {
                continue;
            }
            Overlap overlap = overlapScore(item, queryTokens);
            double score = overlap.score();
            boolean sameCourt = StringUtils.hasText(court)
                    && StringUtils.hasText(item.getCourt())
                    && CourtJudgeMatch.sameCourt(court, item.getCourt());
            boolean sameJudge = sameCourt && CourtJudgeMatch.sameJudge(judge, item);
            if (sameCourt && properties.getCaseRerankCourtBoost() > 0) {
                score += properties.getCaseRerankCourtBoost();
            }
            if (sameJudge && properties.getCaseRerankJudgeBoost() > 0) {
                score += properties.getCaseRerankJudgeBoost();
            }
            scored.add(new Scored(item, score, sameCourt, sameJudge, overlap.hits()));
        }
        if (scored.isEmpty() && properties.isCaseCauseHardFilter()) {
            log.info("类案案由硬过滤后为空，回退原始命中 size={}", cases.size());
            List<DocumentPanelItem> fallback = new ArrayList<>(cases);
            return limit > 0 ? truncate(fallback, limit) : fallback;
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        if (limit <= 0) {
            List<DocumentPanelItem> out = new ArrayList<>();
            for (Scored s : scored) {
                out.add(s.item());
            }
            return out;
        }
        return selectWithQuota(scored, limit);
    }

    private List<DocumentPanelItem> selectWithQuota(List<Scored> scored, int limit) {
        int quota = Math.max(0, properties.getCaseSameCourtQuota());
        if (quota <= 0 || quota >= limit) {
            return take(scored, limit);
        }
        List<DocumentPanelItem> out = new ArrayList<>();
        Set<DocumentPanelItem> used = new LinkedHashSet<>();
        // 1) 同法官（事实有重叠才进优先配额，避免空壳同院）
        for (Scored s : scored) {
            if (out.size() >= limit) {
                break;
            }
            if (s.sameJudge() && s.factHits() > 0 && used.add(s.item())) {
                out.add(s.item());
            }
        }
        // 2) 同院填配额
        for (Scored s : scored) {
            if (out.size() >= Math.min(limit, quota)) {
                break;
            }
            if (s.sameCourt() && s.factHits() > 0 && used.add(s.item())) {
                out.add(s.item());
            }
        }
        // 3) 全国补满
        for (Scored s : scored) {
            if (out.size() >= limit) {
                break;
            }
            if (used.add(s.item())) {
                out.add(s.item());
            }
        }
        return out;
    }

    private static List<DocumentPanelItem> take(List<Scored> scored, int limit) {
        List<DocumentPanelItem> out = new ArrayList<>();
        for (Scored s : scored) {
            if (out.size() >= limit) {
                break;
            }
            out.add(s.item());
        }
        return out;
    }

    private static List<DocumentPanelItem> truncate(List<DocumentPanelItem> items, int limit) {
        if (items.size() <= limit) {
            return items;
        }
        return new ArrayList<>(items.subList(0, limit));
    }

    private static void addDisputeTokens(CaseAnalysisSessionDocument doc, Set<String> tokens) {
        if (doc == null || doc.getDisputes() == null) {
            return;
        }
        for (CaseDisputeItem d : doc.getDisputes()) {
            if (d == null) {
                continue;
            }
            tokens.addAll(tokenize(d.getTitle()));
            tokens.addAll(tokenize(d.getFactBasis()));
        }
        if (doc.getOrganize() != null && doc.getOrganize().getFacts() != null) {
            for (String f : doc.getOrganize().getFacts()) {
                tokens.addAll(tokenize(f));
            }
        }
    }

    private static Overlap overlapScore(DocumentPanelItem item, Set<String> queryTokens) {
        if (queryTokens.isEmpty()) {
            double base = item.getScore() == null ? 0.0 : item.getScore();
            return new Overlap(base, 0);
        }
        String body = join(item.getSummary(), item.getCourtOpinion(), item.getCaseOverview(), item.getTitle());
        if (!StringUtils.hasText(body)) {
            return new Overlap(0.0, 0);
        }
        Set<String> docTokens = tokenize(body);
        int hit = 0;
        for (String t : queryTokens) {
            if (docTokens.contains(t)) {
                hit++;
            }
        }
        for (String kw : FACT_TOKENS) {
            if (body.contains(kw) && queryTokens.stream().anyMatch(q -> q.contains(kw) || kw.contains(q))) {
                hit++;
            }
        }
        double base = item.getScore() == null ? 0.0 : item.getScore();
        return new Overlap(base + hit * 0.15, hit);
    }

    private static boolean causeMatches(String want, String got) {
        String w = normalizeCause(want);
        String g = normalizeCause(got);
        if (!StringUtils.hasText(w) || !StringUtils.hasText(g)) {
            return true;
        }
        return g.contains(w) || w.contains(g) || sharedCauseCore(w, g);
    }

    private static boolean sharedCauseCore(String a, String b) {
        for (String suffix : List.of("纠纷", "争议", "案件")) {
            String ca = a.replace(suffix, "");
            String cb = b.replace(suffix, "");
            if (ca.length() >= 2 && cb.length() >= 2 && (ca.contains(cb) || cb.contains(ca))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeCause(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", "");
    }

    private static Set<String> tokenize(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (!StringUtils.hasText(text)) {
            return out;
        }
        String compact = text.trim().replaceAll("[\\s\\p{Punct}，。；：、！？]+", "");
        for (int i = 0; i + 2 <= compact.length(); i++) {
            out.add(compact.substring(i, i + 2));
        }
        return out;
    }

    private static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (StringUtils.hasText(p)) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private record Overlap(double score, int hits) {}

    private record Scored(DocumentPanelItem item, double score, boolean sameCourt, boolean sameJudge, int factHits) {}
}
