package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 业务侧消费 PageElement：筛选、列表、向正文追加结构块（E4-A 方案 A）。
 */
public final class MaterialElementConsumer {

    private static final Set<PageLayoutKind> DEFAULT_KINDS =
            EnumSet.of(PageLayoutKind.TABLE, PageLayoutKind.FORM_RECEIPT);

    private MaterialElementConsumer() {}

    public static List<PageElement> list(RecognitionResult recognition, Set<PageLayoutKind> kinds) {
        if (recognition == null || recognition.getElements() == null || recognition.getElements().isEmpty()) {
            return List.of();
        }
        Set<PageLayoutKind> filter = (kinds == null || kinds.isEmpty()) ? DEFAULT_KINDS : kinds;
        List<PageElement> out = new ArrayList<>();
        for (PageElement e : recognition.getElements()) {
            if (e == null || e.getKind() == null || !filter.contains(e.getKind())) {
                continue;
            }
            if (!StringUtils.hasText(payload(e))) {
                continue;
            }
            out.add(e);
        }
        return List.copyOf(out);
    }

    public static List<PageElement> list(RecognitionResult recognition) {
        return list(recognition, DEFAULT_KINDS);
    }

    public static PageElement get(RecognitionResult recognition, String elementId) {
        if (recognition == null
                || recognition.getElements() == null
                || !StringUtils.hasText(elementId)) {
            return null;
        }
        String id = elementId.trim();
        for (PageElement e : recognition.getElements()) {
            if (e != null && id.equals(e.getElementId())) {
                return e;
            }
        }
        return null;
    }

    /**
     * 将尚未出现在 body 中的结构元素追加进正文，控制追加预算。
     */
    public static String appendMissing(
            String body, RecognitionResult recognition, int maxAppendChars, OcrProperties props) {
        if (recognition == null || maxAppendChars < 40) {
            return body == null ? "" : body;
        }
        if (props != null && !props.isElementConsumeEnabled()) {
            return body == null ? "" : body;
        }
        List<PageElement> candidates = list(recognition);
        if (candidates.isEmpty()) {
            return body == null ? "" : body;
        }
        String base = body == null ? "" : body;
        StringBuilder extra = new StringBuilder();
        int used = 0;
        for (PageElement e : candidates) {
            String payload = payload(e);
            if (!StringUtils.hasText(payload)) {
                continue;
            }
            if (alreadyPresent(base, payload)) {
                continue;
            }
            String block = formatBlock(e, payload);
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

    static String payload(PageElement e) {
        if (e == null) {
            return "";
        }
        if (StringUtils.hasText(e.getTableMarkdown())) {
            return e.getTableMarkdown().trim();
        }
        return e.getText() == null ? "" : e.getText().trim();
    }

    static String formatBlock(PageElement e, String payload) {
        String kind = e.getKind() == null ? "UNKNOWN" : e.getKind().name();
        return "【结构元素·"
                + kind
                + "·第"
                + e.getPageNo()
                + "页·"
                + (StringUtils.hasText(e.getElementId()) ? e.getElementId() : "?")
                + "】\n"
                + payload;
    }

    static boolean alreadyPresent(String body, String payload) {
        if (!StringUtils.hasText(body) || !StringUtils.hasText(payload)) {
            return false;
        }
        String base = body.trim();
        String t = payload.trim();
        int probe = Math.min(48, t.length());
        if (base.contains(t.substring(0, probe))) {
            return true;
        }
        if (base.length() >= 16 && t.startsWith(base)) {
            return true;
        }
        // 表头短串：避免重复追加同一 MD 表
        String compact = t.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        String bodyCompact = base.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        int n = Math.min(36, compact.length());
        return n >= 12 && bodyCompact.contains(compact.substring(0, n));
    }
}
