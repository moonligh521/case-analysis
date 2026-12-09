package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 律师确认稿按页切分：兼容展示页标与摘要页标。
 */
final class ConfirmedMaterialPages {

    /** 【附件：采购合同.pdf｜第 1/36 页】 */
    private static final Pattern ATTACHMENT_PAGE =
            Pattern.compile("【附件：[^】]*｜第\\s*(\\d+)(?:/\\d+)?\\s*页】");
    /** 【第1页】或【第1页·IMAGE】 */
    private static final Pattern DIGEST_PAGE =
            Pattern.compile("【第\\s*(\\d+)\\s*页[^】]*】");

    private ConfirmedMaterialPages() {}

    record PageUnit(int pageNo, String text) {}

    static List<PageUnit> split(String confirmedText) {
        if (!StringUtils.hasText(confirmedText)) {
            return List.of();
        }
        String text = confirmedText.trim();
        List<PageUnit> attachment = splitBy(text, ATTACHMENT_PAGE);
        if (!attachment.isEmpty()) {
            return attachment;
        }
        List<PageUnit> digest = splitBy(text, DIGEST_PAGE);
        if (!digest.isEmpty()) {
            return digest;
        }
        return List.of(new PageUnit(1, text));
    }

    private static List<PageUnit> splitBy(String text, Pattern marker) {
        Matcher matcher = marker.matcher(text);
        List<Integer> starts = new ArrayList<>();
        List<Integer> pages = new ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
            pages.add(Integer.parseInt(matcher.group(1)));
        }
        if (starts.isEmpty()) {
            return List.of();
        }
        List<PageUnit> out = new ArrayList<>(starts.size());
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : text.length();
            String body = text.substring(from, to).trim();
            if (StringUtils.hasText(body)) {
                out.add(new PageUnit(pages.get(i), body));
            }
        }
        return out;
    }
}
