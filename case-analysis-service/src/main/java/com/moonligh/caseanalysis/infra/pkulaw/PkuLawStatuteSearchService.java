package com.moonligh.caseanalysis.infra.pkulaw;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.rag.ChineseArticleNumbers;
import com.moonligh.caseanalysis.infra.rag.StatuteArticleLookup;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 北大法宝法规检索：精确 get_article 优先（可解析时）→ 语义 search_article（现行有效）→ 关键词回落。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class PkuLawStatuteSearchService {

    private static final Pattern ARTICLE_NO = Pattern.compile("第[零一二三四五六七八九十百千0-9]+条(?:之[一二三四五六七八九十0-9]+)?");
    private static final Pattern LAW_ARTICLE_CITE =
            Pattern.compile("《([^》]{2,80})》\\s*(第[零一二三四五六七八九十百千0-9]+条(?:之[一二三四五六七八九十0-9]+)?)");
    private static final Pattern LAW_TITLE = Pattern.compile("《([^》]{2,80})》");
    private static final Pattern NUMERIC_ARTICLE = Pattern.compile("(?:第\\s*)?(\\d+)\\s*条(?!之)");
    private static final Pattern PLAIN_NUMERIC_ARTICLE = Pattern.compile("(\\d+)(?:\\.0)?");

    private final PkuLawProperties properties;
    private final PkuLawMcpClient mcpClient;
    private final ObjectMapper objectMapper;
    private final PkuLawQueryCache queryCache;

    public List<DocumentPanelItem> searchStatutes(String query) {
        return searchStatutes(query, properties.getStatuteDefaultTimeliness());
    }

    /**
     * 不限定时效的补检只用于发现历史版本候选；MCP 未提供“某日有效”参数时，
     * 绝不能把该结果标记为行为发生时的确定适用法。
     */
    public List<DocumentPanelItem> searchStatutesIncludingHistoricalCandidates(String query, LocalDate behaviorDate) {
        List<DocumentPanelItem> items = searchStatutes(query, null, behaviorDate);
        for (DocumentPanelItem item : items) {
            if (item != null) {
                item.setHistoricalCandidate(true);
            }
        }
        return items;
    }

    private List<DocumentPanelItem> searchStatutes(String query, String timeliness) {
        return searchStatutes(query, timeliness, null);
    }

    private List<DocumentPanelItem> searchStatutes(String query, String timeliness, LocalDate implementDateEnd) {
        if (!properties.isEnabled() || !StringUtils.hasText(query)) {
            return List.of();
        }
        String q = query.trim();
        String cacheKey = "statute:"
                + (timeliness == null ? "_" : timeliness)
                + ":"
                + (implementDateEnd == null ? "_" : implementDateEnd);
        return queryCache.getOrLoad(cacheKey, q, () -> searchStatutesUncached(q, timeliness, implementDateEnd));
    }

    private List<DocumentPanelItem> searchStatutesUncached(String q, String timeliness, LocalDate implementDateEnd) {
        List<DocumentPanelItem> exactHits = tryExactFromQuery(q);
        try {
            List<DocumentPanelItem> semantic = searchSemantic(q, timeliness, implementDateEnd);
            List<DocumentPanelItem> merged = mergeUnique(exactHits, semantic);
            if (!merged.isEmpty()) {
                return limit(enrichExactArticles(merged));
            }
        } catch (Exception e) {
            log.warn("北大法宝语义法规检索失败: {}", e.getMessage());
            if (!exactHits.isEmpty()) {
                return limit(exactHits);
            }
        }
        try {
            List<DocumentPanelItem> keyword = searchKeyword(q, timeliness, implementDateEnd);
            return limit(mergeUnique(exactHits, keyword));
        } catch (Exception e) {
            log.warn("北大法宝关键词法规检索失败: {}", e.getMessage());
            return limit(exactHits);
        }
    }

    private List<DocumentPanelItem> tryExactFromQuery(String query) {
        Matcher m = LAW_ARTICLE_CITE.matcher(query);
        List<DocumentPanelItem> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        while (m.find()) {
            String title = m.group(1).trim();
            String number = m.group(2).trim();
            String key = title + "|" + number;
            if (!seen.add(key)) {
                continue;
            }
            findExactArticle(title, number).ifPresent(out::add);
            if (out.size() >= Math.max(1, properties.getExactArticleEnrichMax())) {
                break;
            }
        }
        return out;
    }

    private List<DocumentPanelItem> enrichExactArticles(List<DocumentPanelItem> items) {
        if (!properties.isExactArticleEnrich() || items == null || items.isEmpty() || mcpClient == null) {
            return items == null ? List.of() : items;
        }
        int max = Math.max(0, properties.getExactArticleEnrichMax());
        if (max == 0) {
            return items;
        }
        List<DocumentPanelItem> out = new ArrayList<>(items.size());
        int enriched = 0;
        for (DocumentPanelItem item : items) {
            if (item == null) {
                continue;
            }
            boolean thin = !StringUtils.hasText(item.getContent())
                    || item.getContent().length() < 40
                    || item.getContent().startsWith("发文字号")
                    || item.getContent().startsWith("时效");
            if (enriched < max
                    && thin
                    && StringUtils.hasText(item.getName())
                    && StringUtils.hasText(item.getArticleNo())) {
                Optional<DocumentPanelItem> exact = findExactArticle(item.getName(), item.getArticleNo());
                if (exact.isPresent()) {
                    DocumentPanelItem e = exact.get();
                    if (StringUtils.hasText(e.getContent())) {
                        item.setContent(e.getContent());
                    }
                    if (StringUtils.hasText(e.getUrl())) {
                        item.setUrl(e.getUrl());
                    }
                    if (StringUtils.hasText(e.getTimeliness())) {
                        item.setTimeliness(e.getTimeliness());
                    }
                    enriched++;
                }
            }
            out.add(item);
        }
        return out;
    }

    private List<DocumentPanelItem> searchSemantic(String query, String timeliness, LocalDate implementDateEnd) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put(properties.getStatuteSemanticTextField(), query);
        args.put("size", Math.max(1, properties.getStatuteTopK()));
        if (StringUtils.hasText(timeliness)) {
            args.put("timeliness", timeliness.trim());
        }
        if (implementDateEnd != null) {
            args.put("implement_date_end", implementDateEnd.toString());
        }
        log.info("北大法宝 [检索] 法规 strategy=semantic tool={} textField={} timeliness={} implementDateEnd={}",
                properties.getStatuteSemanticTool(),
                properties.getStatuteSemanticTextField(),
                timeliness,
                implementDateEnd);
        JsonNode result = mcpClient.callTool(
                properties.getStatuteSemanticUrl(),
                properties.getStatuteSemanticTool(),
                args);
        return parseStatutes(PkuLawMcpClient.extractTextContent(result));
    }

    /** get_law_list 的入参契约是 {lawInput:{Title,Fulltext,...}}，不能传扁平 fulltext。 */
    private List<DocumentPanelItem> searchKeyword(String query, String timeliness, LocalDate implementDateEnd) {
        Map<String, Object> lawInput = new LinkedHashMap<>();
        String title = extractLawTitle(query);
        if (StringUtils.hasText(title)) {
            lawInput.put("Title", title);
        }
        // 自然语言争点仍以正文检索；Title 与 Fulltext 可同时存在。
        lawInput.put("Fulltext", query);
        if (StringUtils.hasText(timeliness)) {
            lawInput.put("Timeliness", List.of(timeliness.trim()));
        }
        if (implementDateEnd != null) {
            lawInput.put("EndImplementDate", formatKeywordDate(implementDateEnd));
        }
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("lawInput", lawInput);
        log.info("北大法宝 [检索] 法规 strategy=keyword tool={} lawInput={}",
                properties.getStatuteKeywordTool(), lawInput);
        JsonNode result = mcpClient.callTool(
                properties.getStatuteKeywordUrl(),
                properties.getStatuteKeywordTool(),
                args);
        return parseStatutes(PkuLawMcpClient.extractTextContent(result));
    }

    private static String extractLawTitle(String query) {
        Matcher matcher = LAW_TITLE.matcher(query == null ? "" : query);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private static String formatKeywordDate(LocalDate date) {
        return date.getYear() + "." + date.getMonthValue() + "." + date.getDayOfMonth();
    }

    /**
     * 按法规标题 + 条号精确取一条（MCP get_article）；失败或关闭时 empty。
     */
    public Optional<DocumentPanelItem> findExactArticle(String lawName, String articleNo) {
        if (!properties.isEnabled() || mcpClient == null
                || !StringUtils.hasText(lawName) || !StringUtils.hasText(articleNo)) {
            return Optional.empty();
        }
        String url = StringUtils.hasText(properties.getStatuteExactUrl())
                ? properties.getStatuteExactUrl()
                : properties.getStatuteSemanticUrl();
        Integer number = toExactArticleNumberInt(articleNo);
        if (number == null) {
            log.debug("精确取条跳过不可安全解析的条号: law={}, article={}", lawName, articleNo);
            return Optional.empty();
        }
        String tool = StringUtils.hasText(properties.getStatuteExactTool())
                ? properties.getStatuteExactTool()
                : "get_law_item_content";
        try {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("title", lawName.trim());
            args.put("tiao_num", number);
            JsonNode result = mcpClient.callTool(url, tool, args);
            return pickExact(parseStatuteItems(PkuLawMcpClient.extractTextContent(result)), articleNo);
        } catch (Exception e) {
            log.warn("MCP 精确取条失败: law={}, article={}, message={}", lawName, articleNo, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 对没有条号的语义候选做法源规范化。这里明确走 get_law_list，返回值仍只是
     * 候选，调用方必须再用 findExactArticle 校验，不能直接作为可引用依据。
     */
    public List<DocumentPanelItem> findLawCandidates(String lawName, String fulltext) {
        return findLawCandidates(lawName, fulltext, "法律");
    }

    public List<DocumentPanelItem> findLawCandidates(String lawName, String fulltext, String effectiveness) {
        if (!properties.isEnabled() || mcpClient == null || !StringUtils.hasText(lawName)) return List.of();
        try {
            Map<String, Object> lawInput = new LinkedHashMap<>();
            lawInput.put("Title", lawName.trim());
            lawInput.put("Fulltext", StringUtils.hasText(fulltext) ? fulltext.trim() : "");
            lawInput.put("Timeliness", List.of(properties.getStatuteDefaultTimeliness()));
            if (StringUtils.hasText(effectiveness)) {
                lawInput.put("Effectiveness", List.of(effectiveness.trim()));
            }
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("lawInput", lawInput);
            JsonNode result = mcpClient.callTool(properties.getStatuteKeywordUrl(), properties.getStatuteKeywordTool(), args);
            return parseStatutes(PkuLawMcpClient.extractTextContent(result));
        } catch (Exception e) {
            log.warn("北大法宝法规名补全失败: law={}, message={}", lawName, e.getMessage());
            return List.of();
        }
    }

    static String toExactArticleNumber(String articleNo) {
        String digits = StatuteArticleLookup.digitsOnly(articleNo);
        if (!StringUtils.hasText(digits)) {
            String t = articleNo == null ? "" : articleNo.trim();
            if (t.startsWith("第") && t.contains("条")) {
                return t;
            }
            return StringUtils.hasText(t) ? "第" + t + "条" : "";
        }
        try {
            return "第" + ChineseArticleNumbers.toChinese(Integer.parseInt(digits)) + "条";
        } catch (NumberFormatException e) {
            return "第" + digits + "条";
        }
    }

    /** 新 MCP 仅接受整数主条号；带“之”的附款及中文条号不猜测转换。 */
    static Integer toExactArticleNumberInt(String articleNo) {
        if (!StringUtils.hasText(articleNo) || articleNo.contains("之")) {
            return null;
        }
        String text = articleNo.trim();
        Matcher matcher = NUMERIC_ARTICLE.matcher(text);
        if (!matcher.matches()) {
            matcher = PLAIN_NUMERIC_ARTICLE.matcher(text);
        }
        if (!matcher.matches()) {
            return null;
        }
        try {
            return Integer.valueOf(matcher.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Optional<DocumentPanelItem> pickExact(List<DocumentPanelItem> items, String articleNo) {
        if (items == null || items.isEmpty()) {
            return Optional.empty();
        }
        String wantDigits = StatuteArticleLookup.digitsOnly(articleNo);
        DocumentPanelItem fallback = null;
        for (DocumentPanelItem item : items) {
            if (item == null || !StringUtils.hasText(item.getContent())) {
                continue;
            }
            String gotDigits = StatuteArticleLookup.digitsOnly(item.getArticleNo());
            if (StringUtils.hasText(wantDigits) && wantDigits.equals(gotDigits)) {
                return Optional.of(item);
            }
            if (fallback == null) {
                fallback = item;
            }
        }
        return Optional.ofNullable(fallback);
    }

    List<DocumentPanelItem> parseStatutes(String raw) {
        List<DocumentPanelItem> out = parseStatuteItems(raw);
        if (out.isEmpty() && StringUtils.hasText(raw)) {
            String text = raw.trim();
            String content = text.length() > 800 ? text.substring(0, 800) + "…" : text;
            out.add(DocumentPanelItem.statute("北大法宝法规检索结果", null, content, null));
        }
        return out;
    }

    List<DocumentPanelItem> parseStatuteItems(String raw) {
        List<DocumentPanelItem> out = new ArrayList<>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        String text = raw.trim();
        try {
            JsonNode root = objectMapper.readTree(text);
            collectStatutes(root, out);
            if (!out.isEmpty()) {
                return out;
            }
        } catch (Exception ignored) {
            // fall through
        }
        int i = text.indexOf('{');
        int j = text.lastIndexOf('}');
        int ai = text.indexOf('[');
        int aj = text.lastIndexOf(']');
        if (ai >= 0 && (i < 0 || ai < i) && aj > ai) {
            try {
                collectStatutes(objectMapper.readTree(text.substring(ai, aj + 1)), out);
            } catch (Exception ignored) {
                // ignore
            }
        } else if (i >= 0 && j > i) {
            try {
                collectStatutes(objectMapper.readTree(text.substring(i, j + 1)), out);
            } catch (Exception ignored) {
                // ignore
            }
        }
        return out;
    }

    private void collectStatutes(JsonNode node, List<DocumentPanelItem> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode n : node) {
                maybeAddStatute(n, out);
                if (n.isObject() || n.isArray()) {
                    collectStatutes(n, out);
                }
            }
            return;
        }
        if (node.isObject()) {
            for (String key : List.of("result", "Data", "data", "list", "items", "results", "records", "laws", "articles")) {
                if (node.has(key)) {
                    collectStatutes(node.get(key), out);
                }
            }
            maybeAddStatute(node, out);
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> e = fields.next();
                if (e.getValue().isArray() || e.getValue().isObject()) {
                    String k = e.getKey().toLowerCase();
                    if (k.contains("result") || k.contains("data") || k.contains("list")
                            || k.contains("law") || k.contains("article")) {
                        collectStatutes(e.getValue(), out);
                    }
                }
            }
        }
    }

    private void maybeAddStatute(JsonNode n, List<DocumentPanelItem> out) {
        if (n == null || !n.isObject()) {
            return;
        }
        String name = firstText(n, "title", "Title", "lawName", "name", "法规名称", "法规标题");
        String content = firstText(n, "article", "FullText", "fulltext", "content", "text", "original_text", "条文内容");
        String articleNo = firstText(n, "article_number", "articleNo", "number", "tiao_num", "Tiao", "条号");
        if (!StringUtils.hasText(articleNo) && StringUtils.hasText(content)) {
            articleNo = extractArticleNo(content);
        }
        if (!StringUtils.hasText(name) && !StringUtils.hasText(content)) {
            return;
        }
        if (!StringUtils.hasText(name)) {
            name = "相关法规";
        }
        if (!StringUtils.hasText(content)) {
            // 关键词列表接口常无条文正文，拼元数据作摘要
            StringBuilder sb = new StringBuilder();
            String docNo = firstText(n, "doc_no", "DocumentNO", "发文字号");
            String timeliness = firstText(n, "timeliness", "TimelinessDic");
            String effectiveness = firstText(n, "effectiveness", "EffectivenessDic");
            if (StringUtils.hasText(docNo)) {
                sb.append("发文字号：").append(docNo);
            }
            if (StringUtils.hasText(timeliness)) {
                if (sb.length() > 0) {
                    sb.append("；");
                }
                sb.append("时效：").append(timeliness);
            }
            if (StringUtils.hasText(effectiveness)) {
                if (sb.length() > 0) {
                    sb.append("；");
                }
                sb.append("效力：").append(effectiveness);
            }
            content = sb.length() > 0 ? sb.toString() : null;
        }
        for (DocumentPanelItem exist : out) {
            if (name.equals(exist.getName())
                    && ((articleNo == null && exist.getArticleNo() == null)
                    || (articleNo != null && articleNo.equals(exist.getArticleNo())))
                    && ((content == null && exist.getContent() == null)
                    || (content != null && content.equals(exist.getContent())))) {
                return;
            }
        }
        DocumentPanelItem item = DocumentPanelItem.statute(name, articleNo, content, null);
        String effectiveness = firstText(n, "effectiveness", "EffectivenessDic");
        if (StringUtils.hasText(effectiveness)) {
            item.setEffectiveness(effectiveness.trim());
        }
        String timeliness = firstText(n, "timeliness", "TimelinessDic");
        if (StringUtils.hasText(timeliness)) {
            item.setTimeliness(timeliness.trim());
        }
        String url = firstText(n, "url", "Url", "link", "Link");
        if (StringUtils.hasText(url)) {
            item.setUrl(url.trim());
        }
        String implementDate = firstText(n, "implementDate", "ImplementDate", "实施日期", "施行日期");
        if (StringUtils.hasText(implementDate)) {
            item.setImplementDate(implementDate.trim());
        }
        out.add(item);
    }

    private static List<DocumentPanelItem> mergeUnique(
            List<DocumentPanelItem> primary, List<DocumentPanelItem> secondary) {
        Map<String, DocumentPanelItem> merged = new LinkedHashMap<>();
        for (List<DocumentPanelItem> list : List.of(
                primary == null ? List.<DocumentPanelItem>of() : primary,
                secondary == null ? List.<DocumentPanelItem>of() : secondary)) {
            for (DocumentPanelItem item : list) {
                if (item == null) {
                    continue;
                }
                String key = nullToEmpty(item.getName()) + "|" + nullToEmpty(item.getArticleNo())
                        + "|" + prefix(item.getContent(), 40);
                merged.putIfAbsent(key, item);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String prefix(String s, int n) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String extractArticleNo(String content) {
        Matcher m = ARTICLE_NO.matcher(content);
        return m.find() ? m.group() : null;
    }

    private static String firstText(JsonNode n, String... fields) {
        for (String f : fields) {
            if (!n.has(f) || n.get(f).isNull()) {
                continue;
            }
            JsonNode v = n.get(f);
            if (v.isArray() && v.size() > 0) {
                String s = v.get(0).asText();
                if (StringUtils.hasText(s)) {
                    return s.trim();
                }
            } else {
                if (v.isObject() && v.size() > 0) {
                    Iterator<JsonNode> values = v.elements();
                    String s = values.next().asText();
                    if (StringUtils.hasText(s)) {
                        return s.trim();
                    }
                    continue;
                }
                String s = v.asText();
                if (StringUtils.hasText(s)) {
                    return s.trim();
                }
            }
        }
        return null;
    }

    private List<DocumentPanelItem> limit(List<DocumentPanelItem> list) {
        int top = Math.max(1, properties.getStatuteTopK());
        if (list.size() <= top) {
            return list;
        }
        return list.subList(0, top);
    }
}
