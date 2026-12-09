package com.moonligh.caseanalysis.infra.docparse;

import org.springframework.util.StringUtils;

/**
 * 表格 OCR 保守后处理：把「不像新行」的断行粘回上一行，减少金额/型号被拆行。
 * <p>仅用于 TABLE 策略产出；规则偏保守，宁可少粘。
 */
public final class TableOcrPostProcessor {

    private TableOcrPostProcessor() {}

    public static String joinBrokenRows(String raw) {
        if (!StringUtils.hasText(raw)) {
            return raw == null ? "" : raw;
        }
        String[] lines = raw.split("\\R", -1);
        StringBuilder out = new StringBuilder();
        StringBuilder cur = new StringBuilder();
        for (String line : lines) {
            String t = line == null ? "" : line.trim();
            if (t.isEmpty()) {
                flush(out, cur);
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                continue;
            }
            if (cur.length() == 0) {
                cur.append(t);
                continue;
            }
            if (looksLikeNewRow(t)) {
                flush(out, cur);
                cur.append(t);
            } else {
                // 断行粘回：中间不加空格以免拆开金额千分位；若两端皆非空白数字则直接拼接
                cur.append(t);
            }
        }
        flush(out, cur);
        return out.toString().trim();
    }

    private static void flush(StringBuilder out, StringBuilder cur) {
        if (cur.length() == 0) {
            return;
        }
        if (out.length() > 0) {
            out.append('\n');
        }
        out.append(cur);
        cur.setLength(0);
    }

    /** 新行信号：表头标记、序号开头、或含多列分隔。 */
    static boolean looksLikeNewRow(String line) {
        if (!StringUtils.hasText(line)) {
            return false;
        }
        String t = line.trim();
        if (t.startsWith("【表】") || t.startsWith("|---") || t.startsWith("| ---")) {
            return true;
        }
        if (t.matches("^\\d{1,4}([.、．)]\\s*|\\t).*")) {
            return true;
        }
        if (t.indexOf('\t') >= 0 && countChar(t, '\t') >= 2) {
            return true;
        }
        if (t.indexOf('|') >= 0 && countChar(t, '|') >= 2) {
            return true;
        }
        // 短「列名：」不像续行金额碎片
        if (t.matches("^.{1,12}[:：].*") && t.length() <= 40) {
            return true;
        }
        return false;
    }

    private static int countChar(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }
}
