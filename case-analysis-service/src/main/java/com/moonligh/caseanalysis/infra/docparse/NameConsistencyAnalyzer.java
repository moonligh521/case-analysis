package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 同文件专名变体提示（只提示不自动改名）。
 */
public final class NameConsistencyAnalyzer {

    private static final Pattern NAME = Pattern.compile(
            "(?:甲方|乙方|原告|被告|当事人|姓名|名称)[:：\\s]*([\\u4e00-\\u9fff]{2,4})"
                    + "|([\\u4e00-\\u9fff]{2,4})(?=（个人）|先生|女士)");

    private NameConsistencyAnalyzer() {}

    public static List<String> hints(List<RecognizedPage> pages) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (pages == null) {
            return List.of();
        }
        for (RecognizedPage p : pages) {
            if (p.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            String text = OcrContentNormalizer.normalize(p.getMergedText());
            if (!StringUtils.hasText(text)) {
                continue;
            }
            Matcher m = NAME.matcher(text);
            while (m.find()) {
                String n = m.group(1) != null ? m.group(1) : m.group(2);
                if (!StringUtils.hasText(n) || n.length() < 2) {
                    continue;
                }
                if (isStop(n)) {
                    continue;
                }
                counts.merge(n, 1, Integer::sum);
            }
        }
        if (counts.size() < 2) {
            return List.of();
        }
        List<String> names = new ArrayList<>(counts.keySet());
        Set<String> reported = new LinkedHashSet<>();
        List<String> hints = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            for (int j = i + 1; j < names.size(); j++) {
                String a = names.get(i);
                String b = names.get(j);
                if (editDistance(a, b) == 1 && a.length() == b.length()) {
                    String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
                    if (reported.add(key)) {
                        hints.add("疑似同一专名变体：「" + a + "」/「" + b + "」，请对照原件确认（系统未自动改名）");
                    }
                }
            }
        }
        return hints.size() > 5 ? hints.subList(0, 5) : hints;
    }

    private static boolean isStop(String n) {
        return Set.of("合同", "协议", "公司", "有限", "科技", "北京", "湖北", "附件", "证据", "原告", "被告")
                .contains(n);
    }

    static int editDistance(String a, String b) {
        if (a.equals(b)) {
            return 0;
        }
        if (a.length() != b.length()) {
            return Math.abs(a.length() - b.length()) + 1;
        }
        int d = 0;
        for (int i = 0; i < a.length(); i++) {
            if (a.charAt(i) != b.charAt(i)) {
                d++;
            }
        }
        return d;
    }
}
