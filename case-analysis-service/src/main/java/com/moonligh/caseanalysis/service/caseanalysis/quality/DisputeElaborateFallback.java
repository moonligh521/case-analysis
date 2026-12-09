package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * P05 阐述阶段条数回落：若模型把焦点合并过狠，回落到 P04 结构并尽量保留已匹配阐述。
 */
public final class DisputeElaborateFallback {

    private DisputeElaborateFallback() {}

    /**
     * P04 已达最少条数时，P05 条数不足一半（或为空）则触发回落。
     */
    public static boolean shouldFallback(int p04Count, int p05Count) {
        if (p04Count < DisputeQualityGate.MIN_DISPUTES) {
            return p05Count <= 0;
        }
        return p05Count * 2 < p04Count;
    }

    /**
     * 不触发回落则返回 P05（空则用 P04）；触发则按 P04 顺序重建，并把同 id/title 的阐述贴回去。
     */
    public static List<CaseDisputeItem> resolve(List<CaseDisputeItem> p04, List<CaseDisputeItem> p05) {
        List<CaseDisputeItem> candidates = p04 == null ? List.of() : p04;
        List<CaseDisputeItem> elaborated = p05 == null ? List.of() : p05;
        if (elaborated.isEmpty()) {
            return copyAll(candidates);
        }
        if (!shouldFallback(candidates.size(), elaborated.size())) {
            return new ArrayList<>(elaborated);
        }
        Map<String, CaseDisputeItem> byId = indexById(elaborated);
        Map<String, CaseDisputeItem> byTitle = indexByTitle(elaborated);
        List<CaseDisputeItem> out = new ArrayList<>();
        for (CaseDisputeItem c : candidates) {
            if (c == null) {
                continue;
            }
            CaseDisputeItem d = copyLite(c);
            CaseDisputeItem hit = null;
            if (StringUtils.hasText(c.getId())) {
                hit = byId.get(c.getId());
            }
            if (hit == null && StringUtils.hasText(c.getTitle())) {
                hit = byTitle.get(normalizeTitle(c.getTitle()));
            }
            if (hit != null && StringUtils.hasText(hit.getElaboration())) {
                d.setElaboration(hit.getElaboration());
            } else {
                d.setElaboration("");
            }
            out.add(d);
        }
        return out.isEmpty() ? new ArrayList<>(elaborated) : out;
    }

    private static List<CaseDisputeItem> copyAll(List<CaseDisputeItem> in) {
        List<CaseDisputeItem> out = new ArrayList<>();
        for (CaseDisputeItem c : in) {
            if (c != null) {
                out.add(copyLite(c));
            }
        }
        return out;
    }

    private static Map<String, CaseDisputeItem> indexById(List<CaseDisputeItem> list) {
        Map<String, CaseDisputeItem> map = new LinkedHashMap<>();
        for (CaseDisputeItem d : list) {
            if (d != null && StringUtils.hasText(d.getId())) {
                map.put(d.getId(), d);
            }
        }
        return map;
    }

    private static Map<String, CaseDisputeItem> indexByTitle(List<CaseDisputeItem> list) {
        Map<String, CaseDisputeItem> map = new LinkedHashMap<>();
        for (CaseDisputeItem d : list) {
            if (d != null && StringUtils.hasText(d.getTitle())) {
                map.put(normalizeTitle(d.getTitle()), d);
            }
        }
        return map;
    }

    private static CaseDisputeItem copyLite(CaseDisputeItem src) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(src.getId());
        d.setTitle(src.getTitle());
        d.setFactBasis(src.getFactBasis());
        d.setRetrievalQuery(src.getRetrievalQuery());
        d.setElaboration(src.getElaboration() == null ? "" : src.getElaboration());
        return d;
    }

    private static String normalizeTitle(String title) {
        return title == null ? "" : title.trim().replaceAll("[？?。．\\s]", "");
    }
}
