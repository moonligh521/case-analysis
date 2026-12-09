package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 对律师确认稿建立全页/节覆盖索引，不调用模型、不修改 OCR。
 * 索引只告知模型“哪一页可能有什么”，不能替代可引用的原文证据。
 */
final class MaterialEvidenceIndex {

    private static final Pattern PAGE = Pattern.compile("【附件：[^】]*｜第\\s*(\\d+)(?:/\\d+)?\\s*页】");
    private static final Pattern SIGNAL = Pattern.compile(
            "合同|协议|补充|金额|价款|付款|交付|验收|质保|违约|解除|争议|发票|对账|催款|欠款|判决|裁定|聊天|邮件");

    private MaterialEvidenceIndex() {}

    static String build(String confirmedText, int maxChars) {
        if (!StringUtils.hasText(confirmedText)) {
            return "";
        }
        String text = confirmedText.trim();
        Matcher matcher = PAGE.matcher(text);
        List<Integer> starts = new ArrayList<>();
        List<Integer> pages = new ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
            pages.add(Integer.parseInt(matcher.group(1)));
        }
        if (starts.isEmpty()) {
            return unit("全文", text, maxChars);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : text.length();
            String pageText = text.substring(from, to).replaceAll("\\s+", " ").trim();
            String line = unit("第" + pages.get(i) + "页", pageText, 150);
            if (out.length() + line.length() + 1 > Math.max(800, maxChars)) {
                out.append("\n【覆盖说明】其余页已建立本地索引，需补证时按页码读取原文。");
                break;
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static String unit(String ref, String raw, int limit) {
        String compact = raw.replaceAll("\\s+", " ").trim();
        Matcher m = SIGNAL.matcher(compact);
        String signals = "";
        StringBuilder sb = new StringBuilder();
        while (m.find() && sb.indexOf(m.group()) < 0 && sb.length() < 60) {
            if (sb.length() > 0) sb.append('、');
            sb.append(m.group());
        }
        if (sb.length() > 0) signals = "；信号=" + sb;
        String sample = compact.substring(0, Math.min(limit, compact.length()));
        return "【" + ref + "｜已索引" + signals + "】" + sample;
    }
}
