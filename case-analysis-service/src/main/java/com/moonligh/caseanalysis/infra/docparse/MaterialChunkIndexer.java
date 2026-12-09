package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 材料 chunk 索引与关键词检索（E3，无向量依赖）。
 */
public final class MaterialChunkIndexer {

    private static final Pattern TOKEN = Pattern.compile("[\\u4e00-\\u9fff]{2,}|[A-Za-z0-9]{3,}|\\d+(?:\\.\\d+)?\\s*元");

    private MaterialChunkIndexer() {}

    public static List<MaterialChunk> index(RecognitionResult recognition, OcrProperties props) {
        if (recognition == null) {
            return List.of();
        }
        int size = props == null ? 800 : Math.max(200, props.getChunkSizeChars());
        int overlap = props == null ? 120 : Math.max(0, Math.min(size / 2, props.getChunkOverlapChars()));
        String source = sourceText(recognition);
        if (!StringUtils.hasText(source)) {
            return List.of();
        }
        List<PageSpan> spans = buildPageSpans(recognition.getPages());
        List<MaterialChunk> out = new ArrayList<>();
        List<String> windows = SemanticOverlapSplitter.split(source, size, overlap);
        // 用原文偏移近似映射页码：顺序扫描
        int cursor = 0;
        int idx = 1;
        for (String text : windows) {
            if (!StringUtils.hasText(text)) {
                continue;
            }
            int found = source.indexOf(text, Math.max(0, cursor - overlap));
            int start = found >= 0 ? found : cursor;
            int end = Math.min(source.length(), start + text.length());
            int[] pageRange = pageRangeFor(spans, start, Math.max(start, end - 1));
            SemanticAnno anno = annotate(text, pageRange[0], pageRange[1], recognition, props);
            out.add(MaterialChunk.builder()
                    .chunkId("c" + idx++)
                    .pageFrom(pageRange[0])
                    .pageTo(pageRange[1])
                    .charStart(start)
                    .charEnd(end)
                    .text(text)
                    .section(anno.section())
                    .elementType(anno.elementType())
                    .elementId(anno.elementId())
                    .semanticType(anno.semanticType())
                    .build());
            cursor = Math.max(cursor + 1, end - overlap);
        }
        return out;
    }

    public static List<MaterialChunk> retrieve(RecognitionResult recognition, String query, int topK, OcrProperties props) {
        List<MaterialChunk> chunks = resolveChunks(recognition, props);
        return retrieve(chunks, query, topK);
    }

    /**
     * 面向 digest/摘录补全：先丢掉已在 body 中的块，再按 query 排序；无命中时按页序返回新颖块。
     */
    public static List<MaterialChunk> retrieveComplementary(
            RecognitionResult recognition, String body, String query, int topK, OcrProperties props) {
        List<MaterialChunk> chunks = resolveChunks(recognition, props);
        if (chunks.isEmpty() || topK <= 0) {
            return List.of();
        }
        String base = body == null ? "" : body;
        List<MaterialChunk> novel = new ArrayList<>();
        for (MaterialChunk c : chunks) {
            if (c == null || !StringUtils.hasText(c.getText())) {
                continue;
            }
            if (alreadyPresent(base, c.getText())) {
                continue;
            }
            novel.add(c);
        }
        if (novel.isEmpty()) {
            return List.of();
        }
        List<MaterialChunk> ranked = retrieve(novel, query, topK);
        if (!ranked.isEmpty()) {
            return ranked;
        }
        return novel.stream().limit(topK).toList();
    }

    public static List<MaterialChunk> retrieve(List<MaterialChunk> chunks, String query, int topK) {
        if (chunks == null || chunks.isEmpty() || topK <= 0) {
            return List.of();
        }
        Set<String> tokens = tokenize(query);
        if (tokens.isEmpty()) {
            return chunks.stream().limit(topK).toList();
        }
        List<MaterialChunk> scored = new ArrayList<>();
        for (MaterialChunk c : chunks) {
            double s = score(c.getText(), tokens);
            if (s <= 0) {
                continue;
            }
            scored.add(c.toBuilder().score(s).build());
        }
        scored.sort(Comparator.comparingDouble((MaterialChunk c) -> c.getScore() == null ? 0 : c.getScore())
                .reversed()
                .thenComparingInt(MaterialChunk::getPageFrom));
        if (scored.isEmpty()) {
            return chunks.stream().limit(topK).toList();
        }
        return scored.stream().limit(topK).toList();
    }

    /**
     * 将检索片段拼进业务正文：已出现在 body 中的跳过，控制追加预算。
     */
    public static String appendRetrieved(
            String body, List<MaterialChunk> hits, int maxAppendChars) {
        if (hits == null || hits.isEmpty() || maxAppendChars < 40) {
            return body == null ? "" : body;
        }
        String base = body == null ? "" : body;
        StringBuilder extra = new StringBuilder();
        int used = 0;
        for (MaterialChunk c : hits) {
            if (c == null || !StringUtils.hasText(c.getText())) {
                continue;
            }
            String t = c.getText().trim();
            if (alreadyPresent(base, t)) {
                continue;
            }
            String block = "【检索补充·第" + c.getPageFrom()
                    + (c.getPageFrom() == c.getPageTo() ? "" : "-" + c.getPageTo())
                    + "页·"
                    + c.getChunkId()
                    + (StringUtils.hasText(c.getSemanticType()) ? "·" + c.getSemanticType() : "")
                    + "】\n"
                    + t;
            if (used + block.length() + 2 > maxAppendChars) {
                break;
            }
            if (extra.length() > 0) {
                extra.append("\n\n");
            }
            extra.append(block);
            used += block.length() + 2;
        }
        if (extra.length() == 0) {
            return base;
        }
        if (!StringUtils.hasText(base)) {
            return extra.toString();
        }
        return base + "\n\n" + extra;
    }

    static boolean alreadyPresent(String body, String chunkText) {
        if (!StringUtils.hasText(body) || !StringUtils.hasText(chunkText)) {
            return false;
        }
        String base = body.trim();
        String t = chunkText.trim();
        int probeLen = Math.min(40, t.length());
        if (base.contains(t.substring(0, probeLen))) {
            return true;
        }
        // digest 截断：body 是 chunk 前缀
        if (base.length() >= 16 && t.startsWith(base)) {
            return true;
        }
        int n = Math.min(24, Math.min(base.length(), t.length()));
        return n >= 16 && (base.contains(t.substring(0, n)) || t.contains(base.substring(0, Math.min(n, base.length()))));
    }

    private static List<MaterialChunk> resolveChunks(RecognitionResult recognition, OcrProperties props) {
        if (recognition != null && recognition.getChunks() != null && !recognition.getChunks().isEmpty()) {
            return recognition.getChunks();
        }
        return index(recognition, props);
    }

    private static final Pattern CONTRACT_CLAUSE =
            Pattern.compile("第[一二三四五六七八九十百千零〇两\\d]+条");
    private static final Pattern JUDGMENT_FACT =
            Pattern.compile("经审理查明|本院认定下列事实|本院查明");
    private static final Pattern JUDGMENT_REASONING = Pattern.compile("本院认为");
    private static final Pattern JUDGMENT_RESULT = Pattern.compile("判决如下|裁定如下|判决结果");

    /**
     * P2：给 chunk 挂结构/窄语义标签；可选案由级规则（A）。
     */
    static SemanticAnno annotate(
            String chunkText, int pageFrom, int pageTo, RecognitionResult recognition, OcrProperties props) {
        String section = sectionLabel(recognition, pageFrom);
        SemanticAnno base;
        if (recognition != null && recognition.getElements() != null) {
            SemanticAnno fromEl = null;
            for (PageElement e : recognition.getElements()) {
                if (e == null || e.getPageNo() < pageFrom || e.getPageNo() > pageTo) {
                    continue;
                }
                String payload = StringUtils.hasText(e.getTableMarkdown()) ? e.getTableMarkdown() : e.getText();
                if (!overlaps(chunkText, payload)) {
                    continue;
                }
                String et = e.getKind() == null ? "UNKNOWN" : e.getKind().name();
                String st = semanticFromKind(e.getKind());
                fromEl = new SemanticAnno(section, et, e.getElementId(), st);
                break;
            }
            if (fromEl != null) {
                base = fromEl;
            } else {
                base = fromLayout(section, recognition, pageFrom);
            }
        } else {
            base = fromLayout(section, recognition, pageFrom);
        }
        if (props != null && props.isSemanticCaseRulesEnabled()) {
            String caseType = caseSemanticType(chunkText);
            if (StringUtils.hasText(caseType)) {
                return new SemanticAnno(base.section(), base.elementType(), base.elementId(), caseType);
            }
        }
        return base;
    }

    private static SemanticAnno fromLayout(String section, RecognitionResult recognition, int pageFrom) {
        PageLayoutKind layout = layoutForPage(recognition, pageFrom);
        if (layout == PageLayoutKind.TABLE) {
            return new SemanticAnno(section, "TABLE", null, "TABLE_BLOCK");
        }
        if (layout == PageLayoutKind.FORM_RECEIPT) {
            return new SemanticAnno(section, "FORM_RECEIPT", null, "FORM_BLOCK");
        }
        if (layout == PageLayoutKind.PLAIN_TEXT) {
            return new SemanticAnno(section, "PLAIN_TEXT", null, "PLAIN");
        }
        if (layout == PageLayoutKind.CHAT_SCREENSHOT) {
            return new SemanticAnno(section, "CHAT_SCREENSHOT", null, "UNKNOWN");
        }
        if (layout == PageLayoutKind.PHOTO_STAMP) {
            return new SemanticAnno(section, "PHOTO_STAMP", null, "UNKNOWN");
        }
        return new SemanticAnno(section, layout == null ? null : layout.name(), null, "UNKNOWN");
    }

    static String caseSemanticType(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        if (JUDGMENT_RESULT.matcher(text).find()) {
            return "JUDGMENT_RESULT";
        }
        if (JUDGMENT_REASONING.matcher(text).find()) {
            return "JUDGMENT_REASONING";
        }
        if (JUDGMENT_FACT.matcher(text).find()) {
            return "JUDGMENT_FACT";
        }
        if (CONTRACT_CLAUSE.matcher(text).find()) {
            return "CONTRACT_CLAUSE";
        }
        return null;
    }

    private static String semanticFromKind(PageLayoutKind kind) {
        if (kind == PageLayoutKind.TABLE) {
            return "TABLE_BLOCK";
        }
        if (kind == PageLayoutKind.FORM_RECEIPT) {
            return "FORM_BLOCK";
        }
        if (kind == PageLayoutKind.PLAIN_TEXT) {
            return "PLAIN";
        }
        return "UNKNOWN";
    }

    private static PageLayoutKind layoutForPage(RecognitionResult recognition, int pageNo) {
        if (recognition == null || recognition.getPages() == null) {
            return null;
        }
        for (RecognizedPage p : recognition.getPages()) {
            if (p != null && p.getPageNo() == pageNo) {
                return p.getLayoutKind();
            }
        }
        return null;
    }

    private static String sectionLabel(RecognitionResult recognition, int pageNo) {
        if (recognition == null || recognition.getPages() == null) {
            return null;
        }
        for (RecognizedPage p : recognition.getPages()) {
            if (p == null || p.getPageNo() != pageNo || !StringUtils.hasText(p.getMergedText())) {
                continue;
            }
            String first = p.getMergedText().trim().lines().findFirst().orElse("").trim();
            if (first.length() >= 2 && first.length() <= 48 && (first.startsWith("【") || first.contains("工作表"))) {
                return first;
            }
            return "第" + pageNo + "页";
        }
        return null;
    }

    private static boolean overlaps(String chunkText, String payload) {
        if (!StringUtils.hasText(chunkText) || !StringUtils.hasText(payload)) {
            return false;
        }
        String a = compact(chunkText);
        String b = compact(payload);
        if (a.length() < 4 || b.length() < 4) {
            return false;
        }
        String probeA = a.length() > 32 ? a.substring(0, 32) : a;
        String probeB = b.length() > 32 ? b.substring(0, 32) : b;
        return a.contains(probeB) || b.contains(probeA) || a.contains(b) || b.contains(a);
    }

    private static String compact(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    record SemanticAnno(String section, String elementType, String elementId, String semanticType) {}

    static String sourceText(RecognitionResult recognition) {
        if (recognition == null) {
            return "";
        }
        if (StringUtils.hasText(recognition.getContinuousText())) {
            return recognition.getContinuousText().trim();
        }
        if (recognition.getPages() == null || recognition.getPages().isEmpty()) {
            return StringUtils.hasText(recognition.getDigest()) ? recognition.getDigest() : "";
        }
        StringBuilder sb = new StringBuilder();
        for (RecognizedPage p : recognition.getPages()) {
            if (p == null || p.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            String t = OcrContentNormalizer.normalize(p.getMergedText());
            if (!StringUtils.hasText(t)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(t);
        }
        return sb.toString().trim();
    }

    private record PageSpan(int pageNo, int start, int end) {}

    private static List<PageSpan> buildPageSpans(List<RecognizedPage> pages) {
        List<PageSpan> spans = new ArrayList<>();
        if (pages == null) {
            return spans;
        }
        int cursor = 0;
        boolean first = true;
        for (RecognizedPage p : pages) {
            if (p == null || p.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            String t = OcrContentNormalizer.normalize(p.getMergedText());
            if (!StringUtils.hasText(t)) {
                continue;
            }
            if (!first) {
                cursor += 2; // \n\n
            }
            first = false;
            int start = cursor;
            cursor += t.length();
            spans.add(new PageSpan(p.getPageNo(), start, cursor));
        }
        return spans;
    }

    private static int[] pageRangeFor(List<PageSpan> spans, int start, int end) {
        int from = 0;
        int to = 0;
        for (PageSpan s : spans) {
            if (s.end <= start) {
                continue;
            }
            if (s.start >= end && from > 0) {
                break;
            }
            if (s.start < end && s.end > start) {
                if (from == 0) {
                    from = s.pageNo;
                }
                to = s.pageNo;
            }
        }
        if (from == 0) {
            from = spans.isEmpty() ? 1 : spans.get(0).pageNo;
            to = from;
        }
        return new int[] {from, Math.max(from, to)};
    }

    static Set<String> tokenize(String query) {
        Set<String> out = new LinkedHashSet<>();
        if (!StringUtils.hasText(query)) {
            return out;
        }
        Matcher m = TOKEN.matcher(query);
        while (m.find()) {
            out.add(m.group().toLowerCase(Locale.ROOT).trim());
        }
        return out;
    }

    static double score(String text, Set<String> tokens) {
        if (!StringUtils.hasText(text) || tokens == null || tokens.isEmpty()) {
            return 0;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        double s = 0;
        for (String t : tokens) {
            if (!StringUtils.hasText(t)) {
                continue;
            }
            if (lower.contains(t)) {
                s += Math.min(3.0, 1.0 + t.length() / 8.0);
            }
        }
        return s;
    }
}
