package com.moonligh.caseanalysis.infra.rag;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.citation.CitationClaimSupportChecker;
import com.moonligh.caseanalysis.service.citation.CitationClaimSupportChecker.Theme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 按「案情/诉请主张主题」对 RAG 召回法条重排：优先要旨能支撑主张的条文，压制明显冲突的召回噪声。
 */
@Log4j2
@Component
public class StatuteClaimAwareRanker {

    /**
     * @param claimText 案情检索句 / 事实摘要（用于识别主张主题）
     * @param statutes  召回列表（可变顺序；返回新列表）
     */
    public List<DocumentPanelItem> rerank(String claimText, List<DocumentPanelItem> statutes) {
        if (CollectionUtils.isEmpty(statutes)) {
            return List.of();
        }
        Set<Theme> draftThemes = CitationClaimSupportChecker.detectThemes(claimText);
        Set<Theme> meaningful = CitationClaimSupportChecker.meaningfulThemes(draftThemes);
        if (meaningful.isEmpty()) {
            return new ArrayList<>(statutes);
        }

        List<Scored> supporting = new ArrayList<>();
        List<Scored> neutral = new ArrayList<>();
        List<Scored> conflicting = new ArrayList<>();

        for (DocumentPanelItem item : statutes) {
            if (item == null) {
                continue;
            }
            String content = item.getContent();
            Scored scored = new Scored(item, milvusScore(item), themeOverlap(meaningful, content));
            if (!StringUtils.hasText(content)) {
                neutral.add(scored);
                continue;
            }
            String conflict = CitationClaimSupportChecker.conflictReason(
                    CitationClaimSupportChecker.joinThemesAsPseudoContextPublic(meaningful), content);
            if (conflict != null) {
                conflicting.add(scored);
            } else if (CitationClaimSupportChecker.articleSupportsDraft(draftThemes, content)) {
                supporting.add(scored);
            } else {
                neutral.add(scored);
            }
        }

        Comparator<Scored> bySupportThenScore = Comparator
                .comparingInt(Scored::overlap).reversed()
                .thenComparing(Comparator.comparingDouble(Scored::score).reversed());

        supporting.sort(bySupportThenScore);
        neutral.sort(Comparator.comparingDouble(Scored::score).reversed());

        List<DocumentPanelItem> out = new ArrayList<>();
        for (Scored s : supporting) {
            out.add(s.item());
        }
        for (Scored s : neutral) {
            out.add(s.item());
        }
        // 已有可支撑条文时，不再把冲突条文塞进可用列表（避免「只剩第二十八条」类噪声）
        if (out.isEmpty()) {
            log.warn("主张主题重排后无支撑/中性条文，召回冲突条数={}，将返回空列表以免误导成文",
                    conflicting.size());
        } else if (!conflicting.isEmpty()) {
            log.info("主张主题重排：supporting={}, neutral={}, demotedConflict={}",
                    supporting.size(), neutral.size(), conflicting.size());
        }
        return out;
    }

    /**
     * 截断时保留全部「要旨可支撑主张」的条文；仅对中性噪声按 limit 补齐。
     * 符合多少条支撑条文就保留多少，不被 topK 裁掉。
     */
    public List<DocumentPanelItem> limitPreservingSupporting(String claimText,
                                                             List<DocumentPanelItem> ranked,
                                                             int limit) {
        if (CollectionUtils.isEmpty(ranked)) {
            return List.of();
        }
        int cap = Math.max(1, limit);
        Set<Theme> draftThemes = CitationClaimSupportChecker.detectThemes(claimText);
        Set<Theme> meaningful = CitationClaimSupportChecker.meaningfulThemes(draftThemes);
        if (meaningful.isEmpty()) {
            return ranked.size() <= cap ? new ArrayList<>(ranked) : new ArrayList<>(ranked.subList(0, cap));
        }

        List<DocumentPanelItem> supporting = new ArrayList<>();
        List<DocumentPanelItem> others = new ArrayList<>();
        for (DocumentPanelItem item : ranked) {
            if (item == null) {
                continue;
            }
            if (StringUtils.hasText(item.getContent())
                    && CitationClaimSupportChecker.articleSupportsDraft(draftThemes, item.getContent())
                    && CitationClaimSupportChecker.conflictReason(
                    CitationClaimSupportChecker.joinThemesAsPseudoContextPublic(meaningful),
                    item.getContent()) == null) {
                supporting.add(item);
            } else {
                others.add(item);
            }
        }

        List<DocumentPanelItem> out = new ArrayList<>(supporting);
        for (DocumentPanelItem item : others) {
            if (out.size() >= Math.max(cap, supporting.size())) {
                break;
            }
            out.add(item);
        }
        return out;
    }

    private static int themeOverlap(Set<Theme> meaningful, String content) {
        if (!StringUtils.hasText(content) || meaningful.isEmpty()) {
            return 0;
        }
        Set<Theme> art = CitationClaimSupportChecker.meaningfulThemes(
                CitationClaimSupportChecker.detectThemes(content));
        int n = 0;
        for (Theme t : meaningful) {
            if (art.contains(t)) {
                n++;
            }
        }
        return n;
    }

    private static double milvusScore(DocumentPanelItem item) {
        return item.getScore() == null ? 0.0 : item.getScore();
    }

    private record Scored(DocumentPanelItem item, double score, int overlap) {
    }
}
