package com.moonligh.caseanalysis.infra.rag;

/**
 * 法条条号中文数字与阿拉伯数字互转（覆盖常见条号范围）。
 */
public final class ChineseArticleNumbers {

    private static final char[] DIGITS = {'零', '一', '二', '三', '四', '五', '六', '七', '八', '九'};

    private ChineseArticleNumbers() {
    }

    public static String toDigits(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = text.replace("第", "").replace("条", "").trim();
        if (s.isEmpty()) {
            return "";
        }
        // 已含阿拉伯数字则抽出
        StringBuilder arabic = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '0' && c <= '9') {
                arabic.append(c);
            }
        }
        if (arabic.length() > 0) {
            return arabic.toString();
        }
        int value = parseChinese(s);
        return value > 0 ? String.valueOf(value) : "";
    }

    public static String toChinese(int n) {
        if (n <= 0) {
            return "";
        }
        if (n < 10) {
            return String.valueOf(DIGITS[n]);
        }
        if (n < 20) {
            return "十" + (n % 10 == 0 ? "" : String.valueOf(DIGITS[n % 10]));
        }
        if (n < 100) {
            int tens = n / 10;
            int ones = n % 10;
            return DIGITS[tens] + "十" + (ones == 0 ? "" : String.valueOf(DIGITS[ones]));
        }
        if (n < 1000) {
            int hundreds = n / 100;
            int rest = n % 100;
            StringBuilder sb = new StringBuilder();
            sb.append(DIGITS[hundreds]).append('百');
            if (rest == 0) {
                return sb.toString();
            }
            if (rest < 10) {
                sb.append('零').append(DIGITS[rest]);
            } else {
                sb.append(toChinese(rest));
            }
            return sb.toString();
        }
        // 千位简化
        int thousands = n / 1000;
        int rest = n % 1000;
        StringBuilder sb = new StringBuilder();
        sb.append(DIGITS[thousands]).append('千');
        if (rest == 0) {
            return sb.toString();
        }
        if (rest < 100) {
            sb.append('零');
        }
        sb.append(toChinese(rest));
        return sb.toString();
    }

    private static int parseChinese(String s) {
        int total = 0;
        int section = 0;
        int number = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int d = digitValue(c);
            if (d >= 0) {
                number = d;
                continue;
            }
            if (c == '十') {
                section += (number == 0 ? 1 : number) * 10;
                number = 0;
            } else if (c == '百') {
                section += (number == 0 ? 1 : number) * 100;
                number = 0;
            } else if (c == '千') {
                section += (number == 0 ? 1 : number) * 1000;
                number = 0;
            } else if (c == '零') {
                // skip
            }
        }
        total += section + number;
        return total;
    }

    private static int digitValue(char c) {
        for (int i = 0; i < DIGITS.length; i++) {
            if (DIGITS[i] == c) {
                return i;
            }
        }
        return -1;
    }
}
