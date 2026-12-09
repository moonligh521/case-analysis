package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 争点标题模板渲染。可选一次性润色仅改标题/排序，不可增删争点或法源（本轮仅模板，不做模型润色）。
 */
@Component
public class DisputeTitleRenderer {

    public List<CaseDisputeItem> render(List<CaseDisputeItem> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return candidates == null ? List.of() : candidates;
        }
        List<CaseDisputeItem> out = new ArrayList<>();
        for (CaseDisputeItem item : candidates) {
            if (item == null) {
                continue;
            }
            if (StringUtils.hasText(item.getTitle())) {
                item.setTitle(item.getTitle().trim());
            }
            out.add(item);
        }
        return out;
    }
}
