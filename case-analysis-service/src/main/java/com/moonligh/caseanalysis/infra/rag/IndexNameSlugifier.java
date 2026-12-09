package com.moonligh.caseanalysis.infra.rag;

import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;

/**
 * 将知识库显示名转为 Milvus collection 名片段（对齐 snail-ai IndexNameSlugifier）。
 * 例：「中华人民共和国民法典」→ zhrmghgmfd
 */
final class IndexNameSlugifier {

    private static final int MAX_SLUG_LENGTH = 48;

    private static final HanyuPinyinOutputFormat PINYIN_FORMAT = new HanyuPinyinOutputFormat();

    static {
        PINYIN_FORMAT.setCaseType(HanyuPinyinCaseType.LOWERCASE);
        PINYIN_FORMAT.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        PINYIN_FORMAT.setVCharType(HanyuPinyinVCharType.WITH_V);
    }

    private IndexNameSlugifier() {
    }

    static String slugify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String base = stripExtension(raw.trim());
        StringBuilder sb = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); i++) {
            char ch = base.charAt(i);
            if (isHan(ch)) {
                appendHanInitial(sb, ch);
                continue;
            }
            if (Character.isLetter(ch)) {
                sb.append(Character.toLowerCase(ch));
            }
        }
        if (sb.length() > MAX_SLUG_LENGTH) {
            return sb.substring(0, MAX_SLUG_LENGTH);
        }
        return sb.toString();
    }

    private static void appendHanInitial(StringBuilder sb, char ch) {
        try {
            String[] pinyins = PinyinHelper.toHanyuPinyinStringArray(ch, PINYIN_FORMAT);
            if (pinyins == null || pinyins.length == 0 || pinyins[0].isEmpty()) {
                return;
            }
            sb.append(pinyins[0].charAt(0));
        } catch (Exception ignored) {
            // 无法转拼音的汉字跳过
        }
    }

    private static boolean isHan(char ch) {
        return Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return name;
        }
        String ext = name.substring(dot + 1);
        if (ext.length() <= 5 && ext.matches("(?i)[a-z0-9]+")) {
            return name.substring(0, dot);
        }
        return name;
    }
}
