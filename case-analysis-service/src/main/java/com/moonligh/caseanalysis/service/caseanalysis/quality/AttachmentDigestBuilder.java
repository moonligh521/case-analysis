package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.material.MaterialSnippetSupport;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 规则生成附件 digest，替代 P02 模型摘要。
 * <p>去冗余优先：合格关键卡不再叠加热点片段；超限时优先保留金额/日期/主体行。</p>
 */
public final class AttachmentDigestBuilder {

    /** 单附件 digest 软上限（硬事实优先裁剪，非盲目砍头） */
    public static final int PER_ITEM_MAX = 4_000;

    /** 全部 digest 合计上限（给 P03 控上下文） */
    public static final int TOTAL_MAX = 24_000;

    private static final Pattern HARD_FACT = Pattern.compile(
            "¥?\\s*[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?\\s*元|[0-9]{4,7}(?:\\.[0-9]+)?\\s*元"
                    + "|价款|付款|支付|金额|合计|甲\\s*方|乙\\s*方|验收单位|供货单位"
                    + "|20\\d{2}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日|20\\d{2}[-/]\\d{1,2}[-/]\\d{1,2}");

    private AttachmentDigestBuilder() {}

    /**
     * 优先 attachmentPacks；否则回退 attachmentTexts。
     */
    public static List<String> build(SyncRunReq req) {
        if (req == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        int remain = TOTAL_MAX;
        List<AttachmentSyncPack> packs = req.getAttachmentPacks();
        if (packs != null && !packs.isEmpty()) {
            int i = 0;
            for (AttachmentSyncPack pack : packs) {
                if (pack == null || remain <= 0) {
                    break;
                }
                String item = formatPack(pack, Math.min(PER_ITEM_MAX, remain), ++i);
                if (!StringUtils.hasText(item)) {
                    continue;
                }
                if (item.length() > remain) {
                    item = item.substring(0, remain);
                }
                out.add(item);
                remain -= item.length();
            }
            return List.copyOf(out);
        }
        List<String> texts = req.getAttachmentTexts();
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        int i = 0;
        for (String text : texts) {
            if (remain <= 0) {
                break;
            }
            String item = formatText("附件" + (++i), text, Math.min(PER_ITEM_MAX, remain));
            if (!StringUtils.hasText(item)) {
                continue;
            }
            if (item.length() > remain) {
                item = item.substring(0, remain);
            }
            out.add(item);
            remain -= item.length();
        }
        return List.copyOf(out);
    }

    private static String formatPack(AttachmentSyncPack pack, int maxChars, int index) {
        String name = StringUtils.hasText(pack.getFileName()) ? pack.getFileName().trim() : ("附件" + index);
        String packBody = StringUtils.hasText(pack.getBody()) ? pack.getBody().trim() : "";
        boolean usableKeyFacts = isUsableKeyFactsBody(pack, packBody);

        StringBuilder body = new StringBuilder();
        // 合同关键卡通常是 JSON，付款计划位于 transaction.paymentTerms 的后半段。
        // 在通用的硬事实裁剪前将它置顶，避免“分期付款”只剩摘要、具体条件被裁掉。
        String contractTerms = extractContractTerms(packBody);
        // 确认稿摘要本身已经是短文本；只有显式结构化 paymentTerms 才置顶，避免与正文重复。
        if (pack.getSource() != null && pack.getSource().contains("CONFIRMED_EXCERPT")
                && !packBody.contains("paymentTerms")) {
            contractTerms = "";
        }
        if (StringUtils.hasText(contractTerms)) {
            body.append("【合同付款/验收关键条款】\n").append(contractTerms);
        }
        // 合格关键卡本身已含硬事实：不再叠加热点片段，避免进 P03 翻倍。
        if (!usableKeyFacts && pack.getCriticalSnippets() != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (AttachmentCriticalSnippet s : pack.getCriticalSnippets()) {
                if (s == null || !StringUtils.hasText(s.getText())) {
                    continue;
                }
                String snip = s.getText().trim();
                if (alreadyCovered(packBody, snip) || !seen.add(normalizeKey(snip))) {
                    continue;
                }
                if (body.length() > 0) {
                    body.append('；');
                }
                body.append(snip);
                if (body.length() >= maxChars / 2) {
                    break;
                }
            }
        }
        if (StringUtils.hasText(packBody)) {
            if (body.length() > 0) {
                body.append('\n');
            }
            body.append(packBody);
        }
        return formatText(name, body.toString(), maxChars);
    }

    /**
     * 从材料关键卡中摘取 paymentTerms 及紧随的验收/质保信息。
     * 不解析业务 JSON：确认稿、兜底卡和旧版卡格式并不完全一致；这里仅保证含付款条款的
     * 原文片段进入 P03，具体结构仍由 P03 负责识别。
     */
    static String extractContractTerms(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String normalized = body.replaceAll("\\s+", " ").trim();
        // 优先结构化关键卡；确认稿未生成 paymentTerms 时，按合同正文锚点兜底。
        int payment = firstAnchor(normalized, "paymentTerms", "费用支付", "合同价款及支付", "付款方式", "付款条件", "质量保证金");
        if (payment < 0) {
            return "";
        }
        int start = Math.max(0, payment - 80);
        int end = Math.min(normalized.length(), payment + 1_800);
        String excerpt = normalized.substring(start, end);
        // 避免把只有“付款信息”标题的表格误当作合同付款计划。
        return containsAny(excerpt, "付款", "支付") && containsAny(excerpt, "%", "元", "验收", "质保")
                ? excerpt : "";
    }

    private static int firstAnchor(String body, String... anchors) {
        int hit = -1;
        for (String anchor : anchors) {
            int index = body.indexOf(anchor);
            if (index >= 0 && (hit < 0 || index < hit)) {
                hit = index;
            }
        }
        return hit;
    }

    private static boolean containsAny(String text, String... keys) {
        for (String key : keys) {
            if (text.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUsableKeyFactsBody(AttachmentSyncPack pack, String packBody) {
        if (!StringUtils.hasText(packBody)) {
            return false;
        }
        String src = pack.getSource() == null ? "" : pack.getSource();
        if (!src.contains("KEY_FACTS")) {
            return false;
        }
        // 确认稿摘要回退仍可能偏长，但已是主题摘录；视为可用，跳过片段叠加。
        if (src.contains("CONFIRMED_EXCERPT")) {
            return true;
        }
        return !MaterialSnippetSupport.isThinCompact(packBody, 80);
    }

    private static boolean alreadyCovered(String body, String snip) {
        if (!StringUtils.hasText(body) || !StringUtils.hasText(snip)) {
            return false;
        }
        String b = normalizeKey(body);
        String s = normalizeKey(snip);
        return s.length() >= 8 && b.contains(s);
    }

    private static String normalizeKey(String s) {
        return s.replaceAll("\\s+", "");
    }

    private static String formatText(String title, String text, int maxChars) {
        // 页码和表格换行是可追溯性的组成部分，不能再压成一行。
        String content = text == null ? "" : text.trim().replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n");
        if (!StringUtils.hasText(content)) {
            return "【" + title + "】（无可用正文）";
        }
        String head = "【" + title + "】";
        int budget = Math.max(16, maxChars - head.length() - 1);
        if (content.length() > budget) {
            content = compactPreferHardFacts(content, budget);
        }
        return head + content;
    }

    /**
     * 超预算时优先保留含金额/日期/主体的行，再补足其余行；避免盲目砍头丢掉价款条款。
     */
    static String compactPreferHardFacts(String content, int budget) {
        if (content.length() <= budget) {
            return content;
        }
        String[] lines = content.split("\\n");
        StringBuilder hard = new StringBuilder();
        StringBuilder soft = new StringBuilder();
        for (String line : lines) {
            if (!StringUtils.hasText(line)) {
                continue;
            }
            String trimmed = line.trim();
            if (HARD_FACT.matcher(trimmed).find()) {
                appendLine(hard, trimmed);
            } else {
                appendLine(soft, trimmed);
            }
        }
        StringBuilder out = new StringBuilder();
        appendWithin(out, hard.toString(), budget);
        if (out.length() < budget) {
            appendWithin(out, soft.toString(), budget);
        }
        if (out.length() == 0) {
            return content.substring(0, Math.max(0, budget - 1)) + "…";
        }
        if (out.length() > budget) {
            return out.substring(0, Math.max(0, budget - 1)) + "…";
        }
        if (out.length() < content.length()) {
            if (out.toString().endsWith("…")) {
                return out.toString();
            }
            return out.length() >= budget
                    ? out.substring(0, Math.max(0, budget - 1)) + "…"
                    : out + "…";
        }
        return out.toString();
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(line);
    }

    private static void appendWithin(StringBuilder out, String chunk, int budget) {
        if (!StringUtils.hasText(chunk) || out.length() >= budget) {
            return;
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
            if (out.length() + 1 >= budget) {
                return;
            }
            out.append('\n');
        }
        int room = budget - out.length();
        if (chunk.length() <= room) {
            out.append(chunk);
        } else if (room > 1) {
            out.append(chunk, 0, room - 1).append('…');
        }
    }
}
