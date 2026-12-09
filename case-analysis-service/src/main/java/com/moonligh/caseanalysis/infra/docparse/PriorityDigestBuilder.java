package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 重要页优先的分层 digest 构建（PRIORITY_V4：同档强制页序 + 可选跨页衔接）。
 */
public final class PriorityDigestBuilder {

    private PriorityDigestBuilder() {}

    public record DigestOutcome(
            String text, boolean truncated, int priorityPageCount, int indexPageCount, String strategy) {}

    public static DigestOutcome build(
            List<RecognizedPage> pages,
            List<String> warnings,
            int pageTotal,
            boolean fileTruncated,
            OcrProperties props) {
        int max = Math.max(64, props.getDigestMaxChars());
        boolean priorityOn = props.isDigestPriorityEnabled();
        int highTh = Math.max(1, props.getDigestHighScoreThreshold());
        int midTh = Math.max(0, props.getDigestMidScoreThreshold());
        int l1Max = Math.max(40, props.getDigestL1SummaryChars());
        int l2Max = Math.max(20, props.getDigestL2SummaryChars());
        int l3Max = Math.max(16, props.getDigestL3LineMaxChars());
        int legacyMax = Math.max(20, props.getPageSummaryMaxChars());

        Map<Integer, String> mergedByPage = new HashMap<>();
        List<ScoredPage> scored = new ArrayList<>();
        int success = 0;
        int unreadable = 0;
        Set<Integer> scoredPages = new LinkedHashSet<>();
        if (pages != null) {
            for (RecognizedPage p : pages) {
                if (p.getStatus() == PageRecognizeStatus.UNREADABLE) {
                    unreadable++;
                    continue;
                }
                if (p.getStatus() != PageRecognizeStatus.SUCCESS
                        || !OcrContentNormalizer.isUseful(p.getMergedText(), props.getUnreadableMinChars())) {
                    continue;
                }
                mergedByPage.merge(
                        p.getPageNo(),
                        p.getMergedText(),
                        (a, b) -> a + "\n" + b);
                if (!scoredPages.add(p.getPageNo())) {
                    continue;
                }
                success++;
                int score = PageImportanceScorer.score(p, pageTotal, props.getUnreadableMinChars());
                PageImportanceScorer.Tier tier = priorityOn
                        ? PageImportanceScorer.tier(score, highTh, midTh)
                        : PageImportanceScorer.Tier.L2;
                scored.add(new ScoredPage(p, score, tier));
            }
        }
        scored.sort(Comparator.comparingInt(ScoredPage::pageNo));

        StringBuilder head = new StringBuilder();
        List<String> toolNotes = RepeatedScanToolAnalyzer.headerNotes(pages, pageTotal);
        if (!toolNotes.isEmpty()) {
            head.append("【扫描工具】").append(String.join("；", toolNotes)).append('\n');
        }
        if (warnings != null && !warnings.isEmpty()) {
            head.append("【识别警告】").append(String.join(" ", warnings)).append('\n');
        }
        if (priorityOn) {
            head.append("【摘要策略】已按重要页优先编入（同档按页序；低信息页仅保留索引）。共 ")
                    .append(pageTotal)
                    .append(" 页，成功 ")
                    .append(success)
                    .append("，异常 ")
                    .append(unreadable)
                    .append("。\n");
        }

        StringBuilder body = new StringBuilder();
        body.append("【已识别摘录】\n");
        Set<Integer> included = new LinkedHashSet<>();
        int priCount = 0;
        boolean hitCap = false;

        if (!priorityOn) {
            for (ScoredPage sp : scored) {
                String block = pageBlock(sp, legacyMax, false, props, mergedByPage);
                if (head.length() + body.length() + block.length() > max) {
                    hitCap = true;
                    break;
                }
                body.append(block);
                included.add(sp.pageNo());
                priCount++;
            }
        } else {
            int headLen = Math.min(head.length(), Math.max(200, (int) (max * 0.08)));
            String headUse = head.length() <= headLen ? head.toString() : head.substring(0, headLen);
            int remain = max - headUse.length();
            int l1Budget = Math.max(100, (int) (remain * 0.62));
            int l2Budget = Math.max(0, (int) (remain * 0.22));
            int l3Budget = Math.max(0, remain - l1Budget - l2Budget);
            head = new StringBuilder(headUse);

            List<ScoredPage> bodyPages = scored.stream()
                    .filter(sp -> sp.tier() == PageImportanceScorer.Tier.L1
                            || sp.tier() == PageImportanceScorer.Tier.L2)
                    .sorted(Comparator.comparingInt(ScoredPage::pageNo))
                    .toList();

            int bodyBudget = l1Budget + l2Budget;
            int bodyUsed = 0;
            for (ScoredPage sp : bodyPages) {
                int sumMax = sp.tier() == PageImportanceScorer.Tier.L1 ? l1Max : l2Max;
                boolean priority = sp.tier() == PageImportanceScorer.Tier.L1;
                String block = pageBlock(sp, sumMax, priority, props, mergedByPage);
                if (bodyUsed + block.length() > bodyBudget) {
                    hitCap = true;
                    break;
                }
                body.append(block);
                included.add(sp.pageNo());
                priCount++;
                bodyUsed += block.length();
            }

            StringBuilder index = new StringBuilder();
            int idxCount = 0;
            int l3Used = 0;
            for (ScoredPage sp : scored) {
                if (included.contains(sp.pageNo())) {
                    continue;
                }
                String line = indexLine(sp, l3Max, props);
                if (l3Used + line.length() > l3Budget) {
                    hitCap = true;
                    break;
                }
                index.append(line);
                l3Used += line.length();
                idxCount++;
            }

            StringBuilder all = new StringBuilder();
            if (hitCap || fileTruncated) {
                all.append("【篇幅限制】摘要已按预算截取或文件超页，未纳入部分请打开原件查看（共 ")
                        .append(pageTotal)
                        .append(" 页）。\n");
            }
            all.append(head).append(body);
            List<CriticalSnippetHelper.PageTextSource> pageSources = new ArrayList<>();
            if (pages != null) {
                for (RecognizedPage p : pages) {
                    if (p == null || p.getStatus() != PageRecognizeStatus.SUCCESS) {
                        continue;
                    }
                    pageSources.add(new CriticalSnippetHelper.PageTextSource(p.getPageNo(), p.getMergedText()));
                }
            }
            List<String> pins = CriticalSnippetHelper.missingSnippets(pageSources, all.toString(), 6, 72);
            if (!pins.isEmpty()) {
                StringBuilder pinBlock = new StringBuilder("【关键片段保底】\n");
                for (String pin : pins) {
                    pinBlock.append("- ").append(pin).append('\n');
                }
                int room = max - all.length();
                if (room > 40) {
                    String pb = pinBlock.toString();
                    if (pb.length() > room) {
                        pb = pb.substring(0, room);
                    }
                    all.append(pb);
                }
            }
            if (index.length() > 0) {
                all.append("【页码索引】\n").append(index);
            }
            String text = all.toString().trim();
            if (text.length() > max) {
                text = text.substring(0, max);
                hitCap = true;
            }
            return new DigestOutcome(
                    text, hitCap || fileTruncated, priCount, idxCount, "PRIORITY_V4");
        }

        StringBuilder all = new StringBuilder();
        if (hitCap || fileTruncated) {
            all.append("【篇幅限制】摘要已按预算截取或文件超页，未纳入部分请打开原件查看（共 ")
                    .append(pageTotal)
                    .append(" 页）。\n");
        }
        all.append(head).append(body);
        String text = all.toString().trim();
        if (text.length() > max) {
            text = text.substring(0, max);
            hitCap = true;
        }
        return new DigestOutcome(text, hitCap || fileTruncated, priCount, 0, "SEQUENTIAL");
    }

    private static String pageBlock(
            ScoredPage sp,
            int sumMax,
            boolean priority,
            OcrProperties props,
            Map<Integer, String> mergedByPage) {
        StringBuilder sb = new StringBuilder();
        if (props != null && props.isDigestOverlapEnabled() && sp.pageNo() > 1) {
            String prev = mergedByPage == null ? null : mergedByPage.get(sp.pageNo() - 1);
            String tail = overlapTail(prev, props.getDigestPageOverlapChars());
            if (OcrContentNormalizer.isUseful(tail, props.getUnreadableMinChars())) {
                sb.append("【跨页衔接·上页末】").append(tail).append('\n');
            }
        }
        int max = layoutAwareMax(sp.page(), sumMax, props);
        String source = mergedByPage != null && mergedByPage.containsKey(sp.pageNo())
                ? mergedByPage.get(sp.pageNo())
                : sp.page().getMergedText();
        String body = CriticalSnippetHelper.summarizePreferCritical(
                OcrContentNormalizer.normalize(source), max);
        String tag = priority ? "·优先" : "";
        String kind = sp.page().getLayoutKind() == null ? "" : "·" + sp.page().getLayoutKind().name();
        sb.append("【第")
                .append(sp.pageNo())
                .append("页·")
                .append(sp.page().getRoute())
                .append(kind)
                .append(tag)
                .append("】\n")
                .append(body)
                .append('\n');
        return sb.toString();
    }

    static String overlapTail(String merged, int maxChars) {
        if (!StringUtils.hasText(merged)) {
            return "";
        }
        String n = OcrContentNormalizer.normalize(merged);
        if (!StringUtils.hasText(n)) {
            return "";
        }
        int cap = Math.max(16, maxChars);
        if (n.length() <= cap) {
            return n;
        }
        return n.substring(n.length() - cap);
    }

    private static String indexLine(ScoredPage sp, int max, OcrProperties props) {
        int m = layoutAwareMax(sp.page(), max, props);
        String clue = CriticalSnippetHelper.summarizePreferCritical(
                OcrContentNormalizer.normalize(sp.page().getMergedText()), m);
        String kind = sp.page().getLayoutKind() == null ? "" : "·" + sp.page().getLayoutKind().name();
        return "第" + sp.pageNo() + "页·" + sp.page().getRoute() + kind + "·" + clue + "\n";
    }

    /** 表/聊天/单据差异化摘要长度；表格不再强制压到很短，避免总价行被裁掉。 */
    static int layoutAwareMax(RecognizedPage page, int baseMax, OcrProperties props) {
        if (props == null || !props.isDigestLayoutQuotaEnabled() || page == null || page.getLayoutKind() == null) {
            return baseMax;
        }
        return switch (page.getLayoutKind()) {
            case TABLE -> {
                int tableCap = Math.max(40, props.getDigestTableSummaryChars());
                if (baseMax >= 240) {
                    yield Math.max(tableCap, Math.min(baseMax, 280));
                }
                yield Math.min(baseMax, Math.max(tableCap, 120));
            }
            case CHAT_SCREENSHOT -> Math.min(baseMax, Math.max(40, props.getDigestChatSummaryChars()));
            case FORM_RECEIPT -> Math.min(baseMax, Math.max(40, props.getDigestFormSummaryChars()));
            case PHOTO_STAMP -> Math.min(baseMax, Math.max(40, props.getDigestPhotoSummaryChars()));
            default -> baseMax;
        };
    }

    private record ScoredPage(RecognizedPage page, int score, PageImportanceScorer.Tier tier) {
        int pageNo() {
            return page.getPageNo();
        }
    }
}
