package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import org.springframework.util.StringUtils;

/** 承办法院 / 承办法官与法宝命中字段的宽松匹配。 */
public final class CourtJudgeMatch {

    private CourtJudgeMatch() {}

    public static boolean sameCourt(String want, String got) {
        String w = normalize(want);
        String g = normalize(got);
        if (!StringUtils.hasText(w) || !StringUtils.hasText(g)) {
            return false;
        }
        if (g.contains(w) || w.contains(g)) {
            return true;
        }
        String wc = courtCore(w);
        String gc = courtCore(g);
        return StringUtils.hasText(wc) && StringUtils.hasText(gc) && (gc.contains(wc) || wc.contains(gc));
    }

    /** 去掉院级后缀，便于「太原中院」对齐「太原市中级人民法院」。 */
    private static String courtCore(String normalized) {
        return normalized
                .replace("人民法院", "")
                .replace("中级", "")
                .replace("高级", "")
                .replace("基层", "")
                .replace("中院", "")
                .replace("高院", "")
                .replace("法院", "")
                .replace("市", "")
                .replace("区", "")
                .replace("县", "");
    }

    public static boolean sameJudge(String want, DocumentPanelItem item) {
        if (!StringUtils.hasText(want) || item == null) {
            return false;
        }
        String w = normalize(want);
        if (item.getStaff() != null) {
            for (CaseStaff s : item.getStaff()) {
                if (s != null && nameMatches(w, s.getName())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean nameMatches(String wantNorm, String name) {
        String n = normalize(name);
        if (!StringUtils.hasText(n)) {
            return false;
        }
        return n.contains(wantNorm) || wantNorm.contains(n);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", "");
    }
}
