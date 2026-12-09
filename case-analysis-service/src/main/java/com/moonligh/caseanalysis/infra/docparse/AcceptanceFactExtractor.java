package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** 从页段文本抽取验收上下文与普通/整改风险事实，供 {@link LargeMaterialFactMapper} 使用。 */
public final class AcceptanceFactExtractor {

    static final List<String> ACCEPTANCE_CONTEXT_TERMS = List.of(
            "验收单", "验收表", "项目验收", "到货验收", "初验",
            "终验", "竣工验收", "验收合格", "验收不合格", "验收时间");

    static final List<String> RECTIFICATION_TERMS = List.of(
            "整改", "需要进一步整改", "整改内容", "整改事项",
            "资料缺失", "培训未进行", "未进行", "进一步优化",
            "缺陷", "不合格", "未完成", "维修");

    private static final List<String> RECTIFICATION_SECTION_MARKERS = List.of(
            "需要进一步整改", "整改内容", "整改事项", "待整改");

    private static final List<String> RECTIFICATION_HEADERS = List.of(
            "需要进一步整改的内容及项目", "需要整改的内容及项目",
            "整改内容", "整改事项", "待整改事项");

    private static final List<String> SECTION_TITLE_REJECT = List.of(
            "工程增减情况", "工程增（减）减情况", "合同金额", "主要工程内容",
            "竣工验收结论", "参加验收");

    private static final Pattern SECTION_BOUNDARY = Pattern.compile(
            "(?:^|[\n\r])(?:工程增[（(]?减[）)]?|竣工验收结论|参加验收|合同金额|主要工程内容)");

    private static final Pattern NUMBERED_ITEM = Pattern.compile(
            "(?<![\\d.])(?:(?<=^)|(?<=[\\n\\r；;：:])|(?<=\\s))" +
            "([1-9]\\d{0,1})\\s*[、．.](?=\\s*[^\\d])");

    private static final Pattern LIST_ITEM_START = Pattern.compile(
            "(?m)(?:^|\\n|(?<=[；;]))\\s*(?:\\d+\\s*[、．.]|[①②③④⑤⑥⑦⑧⑨⑩]|[（(][一二三四五六七八九十0-9]+[）)])\\s*");

    private record NumberedStart(int number, int markerStart, int contentStart) {}

    private static final Pattern NUMBER_PREFIX = Pattern.compile(
            "^[\\s\\d、.()（）①②③④⑤⑥⑦⑧⑨⑩]+");

    private static final Pattern CIRCLE_PREFIX = Pattern.compile("^[①②③④⑤⑥⑦⑧⑨⑩]+");

    private static final Pattern ACCEPTANCE_QUOTE = Pattern.compile(
            "[^。\\n\\r]{0,120}(?:验收单|验收表|项目验收|到货验收|初验|终验|竣工验收|验收合格|验收不合格|验收时间)[^。\\n\\r]{0,160}");

    private static final Pattern MEANINGFUL_CONTENT = Pattern.compile("[\\u4e00-\\u9fff0-9（）()]");

    public record Extraction(
            boolean acceptanceContext,
            List<String> normalAcceptanceQuotes,
            List<String> rectificationItems,
            String acceptanceContextKind) {}

    public Extraction extract(String pageText) {
        if (!StringUtils.hasText(pageText)) {
            return new Extraction(false, List.of(), List.of(), "GENERAL_ACCEPTANCE");
        }
        boolean acceptanceContext = containsAny(pageText, ACCEPTANCE_CONTEXT_TERMS);
        if (!acceptanceContext) {
            return new Extraction(false, List.of(), List.of(), "GENERAL_ACCEPTANCE");
        }
        String kind = resolveAcceptanceContextKind(pageText);
        List<String> quotes = extractNormalAcceptanceQuotes(pageText);
        boolean risk = containsAny(pageText, RECTIFICATION_TERMS);
        List<String> items = risk ? extractRectificationItems(pageText) : List.of();
        return new Extraction(true, quotes, items, kind);
    }

    List<String> extractRectificationItems(String pageText) {
        LinkedHashSet<String> items = new LinkedHashSet<>();
        int start = earliestMarkerIndex(pageText);
        if (start >= 0) {
            String section = sliceSection(pageText, start);
            section = stripRectificationHeader(section);
            for (String raw : splitNumberedItems(section)) {
                String item = cleanItem(raw);
                if (isValidRectificationItem(item)) {
                    items.add(item);
                }
                if (items.size() >= 8) {
                    break;
                }
            }
        }
        if (items.isEmpty()) {
            extractRiskSentences(pageText, items);
        }
        return List.copyOf(items);
    }

    static List<String> splitNumberedItems(String section) {
        if (!StringUtils.hasText(section)) {
            return List.of();
        }
        List<NumberedStart> sequential = findSequentialStarts(section);
        if (sequential.size() >= 2 && isInlineSequentialSection(section, sequential)) {
            List<String> items = new ArrayList<>();
            for (int i = 0; i < sequential.size(); i++) {
                int from = sequential.get(i).contentStart();
                int to = i + 1 < sequential.size()
                        ? sequential.get(i + 1).markerStart()
                        : section.length();
                items.add(section.substring(from, to));
            }
            return items;
        }
        List<MatchResult> starts = LIST_ITEM_START.matcher(section).results().toList();
        if (starts.isEmpty()) {
            return splitByNewLineOrSemicolon(section);
        }
        List<String> items = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i).end();
            int to = i + 1 < starts.size() ? starts.get(i + 1).start() : section.length();
            items.add(section.substring(from, to));
        }
        return items;
    }

    private static List<NumberedStart> findSequentialStarts(String section) {
        List<NumberedStart> candidates = new ArrayList<>();
        Matcher matcher = NUMBERED_ITEM.matcher(section);
        while (matcher.find()) {
            int number = Integer.parseInt(matcher.group(1));
            candidates.add(new NumberedStart(number, matcher.start(), matcher.end()));
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<NumberedStart> accepted = new ArrayList<>();
        for (NumberedStart candidate : candidates) {
            if (accepted.isEmpty()) {
                if (candidate.number() == 1 || candidates.size() == 1) {
                    accepted.add(candidate);
                }
            } else if (candidate.number() == accepted.get(accepted.size() - 1).number() + 1) {
                accepted.add(candidate);
            }
        }
        return accepted.size() >= 2 ? accepted : List.of();
    }

    private static boolean isInlineSequentialSection(String section, List<NumberedStart> sequential) {
        for (int i = 0; i < sequential.size() - 1; i++) {
            String between = section.substring(sequential.get(i).contentStart(), sequential.get(i + 1).markerStart());
            if (!between.contains("\n") && !between.contains("\r")) {
                return true;
            }
        }
        return false;
    }

    private static List<String> splitByNewLineOrSemicolon(String section) {
        List<String> items = new ArrayList<>();
        for (String part : section.split("[\\n\\r；;]+")) {
            if (StringUtils.hasText(part)) {
                items.add(part);
            }
        }
        return items;
    }

    private static String stripRectificationHeader(String section) {
        if (!StringUtils.hasText(section)) {
            return "";
        }
        String trimmed = section.trim();
        String matched = null;
        for (String header : RECTIFICATION_HEADERS) {
            if (trimmed.startsWith(header) && (matched == null || header.length() > matched.length())) {
                matched = header;
            }
        }
        if (matched == null) {
            return trimmed;
        }
        String rest = trimmed.substring(matched.length()).replaceFirst("^[：:\\s\\n\\r]+", "");
        return rest.trim();
    }

    private static int earliestMarkerIndex(String text) {
        int earliest = -1;
        for (String marker : RECTIFICATION_SECTION_MARKERS) {
            int idx = text.indexOf(marker);
            if (idx >= 0 && (earliest < 0 || idx < earliest)) {
                earliest = idx;
            }
        }
        return earliest;
    }

    private static String sliceSection(String text, int start) {
        int from = start;
        int to = Math.min(text.length(), start + 1200);
        Matcher boundary = SECTION_BOUNDARY.matcher(text.substring(from));
        if (boundary.find() && boundary.start() > 0) {
            to = Math.min(to, from + boundary.start());
        }
        return text.substring(from, to);
    }

    private static void extractRiskSentences(String pageText, LinkedHashSet<String> items) {
        for (String term : RECTIFICATION_TERMS) {
            int idx = pageText.indexOf(term);
            while (idx >= 0 && items.size() < 8) {
                int sentenceStart = Math.max(0, Math.max(pageText.lastIndexOf('。', idx), pageText.lastIndexOf('\n', idx)) + 1);
                int sentenceEnd = pageText.indexOf('。', idx);
                if (sentenceEnd < 0) {
                    sentenceEnd = Math.min(pageText.length(), idx + 120);
                } else {
                    sentenceEnd++;
                }
                String sentence = cleanItem(pageText.substring(sentenceStart, sentenceEnd));
                if (isValidRectificationItem(sentence) && containsAny(sentence, RECTIFICATION_TERMS)) {
                    items.add(sentence);
                }
                idx = pageText.indexOf(term, idx + term.length());
            }
        }
    }

    private static String cleanItem(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String item = raw.replaceAll("【附件：[^】]+】", "").trim();
        item = NUMBER_PREFIX.matcher(item).replaceFirst("").trim();
        item = CIRCLE_PREFIX.matcher(item).replaceFirst("").trim();
        item = item.replaceAll("\\s+", " ");
        item = item.replaceAll("[；;。]+$", "").trim();
        for (String title : SECTION_TITLE_REJECT) {
            int idx = item.indexOf(title);
            if (idx > 0) {
                item = item.substring(0, idx).trim();
            }
        }
        item = item.replaceAll("\\s+[1-9]\\d{0,1}\\s*[、．.]\\s*$", "").trim();
        return item.replaceAll("[；;。]+$", "").trim();
    }

    static boolean isValidRectificationItem(String item) {
        if (!StringUtils.hasText(item) || item.length() < 4) {
            return false;
        }
        for (String header : RECTIFICATION_HEADERS) {
            if (item.equals(header) || item.startsWith(header + "：") || item.startsWith(header + ":")) {
                return false;
            }
        }
        for (String title : SECTION_TITLE_REJECT) {
            if (item.equals(title) || item.startsWith(title)) {
                return false;
            }
        }
        if (item.matches("^[\\d\\s、.()（）]+$")) {
            return false;
        }
        return MEANINGFUL_CONTENT.matcher(item).find();
    }

    private static List<String> extractNormalAcceptanceQuotes(String pageText) {
        LinkedHashSet<String> quotes = new LinkedHashSet<>();
        Matcher matcher = ACCEPTANCE_QUOTE.matcher(pageText);
        while (matcher.find() && quotes.size() < 4) {
            String quote = matcher.group().trim();
            if (quote.length() >= 6) {
                quotes.add(quote);
            }
        }
        if (quotes.isEmpty() && pageText.contains("验收表")) {
            int idx = pageText.indexOf("验收表");
            int from = Math.max(0, idx - 40);
            int to = Math.min(pageText.length(), idx + 80);
            quotes.add(pageText.substring(from, to).trim());
        }
        return List.copyOf(quotes);
    }

    private static String resolveAcceptanceContextKind(String pageText) {
        if (containsAny(pageText, List.of("项目验收", "总包", "施工单位", "建设工程项目验收"))) {
            return "PROJECT_OR_GENERAL_ACCEPTANCE";
        }
        if (pageText.contains("到货验收")) {
            return "DELIVERY_ACCEPTANCE";
        }
        if (pageText.contains("终验") || pageText.contains("竣工验收")) {
            return "FINAL_ACCEPTANCE_CONTEXT";
        }
        return "GENERAL_ACCEPTANCE";
    }

    static boolean containsAny(String text, List<String> terms) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String term : terms) {
            if (text.contains(term)) {
                return true;
            }
        }
        return false;
    }

    /** 规范化 quote，供 factKey 幂等计算。 */
    static String normalizeQuote(String quote) {
        return quote == null ? "" : quote.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
