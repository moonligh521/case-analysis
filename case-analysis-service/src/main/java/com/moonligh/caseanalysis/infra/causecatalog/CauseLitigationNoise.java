package com.moonligh.caseanalysis.infra.causecatalog;

import java.util.Comparator;
import java.util.List;
import org.springframework.util.StringUtils;

/** 诉讼成本用语，不作为案由证据。短语按长度降序删除，避免「保全保险费」变成残留「保险费」。 */
public final class CauseLitigationNoise {

    static final List<String> PHRASES = List.of(
                    "保全保险费",
                    "诉讼保险",
                    "诉讼费",
                    "律师费",
                    "保全费",
                    "公告费",
                    "鉴定费",
                    "执行费",
                    "受理费")
            .stream()
            .sorted(Comparator.comparingInt(String::length).reversed())
            .toList();

    private CauseLitigationNoise() {}

    public static String strip(String normalizedEvidence) {
        if (!StringUtils.hasText(normalizedEvidence)) {
            return "";
        }
        String s = normalizedEvidence;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String p : PHRASES) {
                int i = s.indexOf(p);
                if (i >= 0) {
                    s = s.substring(0, i) + s.substring(i + p.length());
                    changed = true;
                }
            }
        }
        return s;
    }
}
