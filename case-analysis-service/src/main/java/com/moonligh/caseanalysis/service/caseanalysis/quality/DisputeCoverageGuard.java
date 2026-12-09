package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 争议焦点诉争覆盖：诉争层不足时用 analysisFocus 或事实种子补标题。
 */
@Component
public class DisputeCoverageGuard {

    private static final String[] LEGAL_MARKERS = {
        "成立", "效力", "责任", "抗辩", "清偿", "违约", "给付", "是否应", "应否", "能否对抗", "法律关系", "是否", "条件"
    };

    private static final int MIN_LEGAL = 2;

    /** 空分析重点时也至少凑到该条数（与 {@link DisputeQualityGate#MIN_DISPUTES} 对齐）。 */
    private static final int MIN_TOTAL = DisputeQualityGate.MIN_DISPUTES;

    public List<CaseDisputeItem> ensureLegalCoverage(List<CaseDisputeItem> disputes, String analysisFocus) {
        return ensureLegalCoverage(disputes, analysisFocus, List.of());
    }

    public List<CaseDisputeItem> ensureLegalCoverage(
            List<CaseDisputeItem> disputes, String analysisFocus, List<String> factSeeds) {
        List<CaseDisputeItem> list = disputes == null ? new ArrayList<>() : new ArrayList<>(disputes);
        int legal = 0;
        for (CaseDisputeItem d : list) {
            if (isLegalFocus(d == null ? null : d.getTitle())) {
                legal++;
            }
        }
        if (StringUtils.hasText(analysisFocus) && legal < MIN_LEGAL) {
            for (String part : splitFocus(analysisFocus)) {
                if (legal >= MIN_LEGAL) {
                    break;
                }
                if (!StringUtils.hasText(part)) {
                    continue;
                }
                String title = part.trim();
                if (title.length() > 80) {
                    title = title.substring(0, 80);
                }
                if (alreadyHasTitle(list, title)) {
                    continue;
                }
                CaseDisputeItem item = new CaseDisputeItem();
                item.setId("focus-" + UUID.randomUUID().toString().substring(0, 8));
                item.setTitle(title);
                item.setFactBasis("根据用户分析重点补全的诉争焦点");
                item.setRetrievalQuery(title);
                list.add(item);
                legal++;
            }
        }
        if (list.size() < MIN_TOTAL) {
            list = DisputeQualityGate.padFromSeeds(list, factSeeds);
        }
        return list;
    }

    static boolean isLegalFocus(String title) {
        if (!StringUtils.hasText(title)) {
            return false;
        }
        String t = title.toLowerCase(Locale.ROOT);
        for (String m : LEGAL_MARKERS) {
            if (t.contains(m.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> splitFocus(String analysisFocus) {
        String[] parts = analysisFocus.split("[；;。！？\n]|\\s{2,}");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            if (StringUtils.hasText(p) && p.trim().length() >= 4) {
                out.add(p.trim());
            }
        }
        if (out.isEmpty() && StringUtils.hasText(analysisFocus)) {
            out.add(analysisFocus.trim());
        }
        return out;
    }

    private static boolean alreadyHasTitle(List<CaseDisputeItem> list, String title) {
        for (CaseDisputeItem d : list) {
            if (d != null && title.equals(d.getTitle())) {
                return true;
            }
        }
        return false;
    }
}
