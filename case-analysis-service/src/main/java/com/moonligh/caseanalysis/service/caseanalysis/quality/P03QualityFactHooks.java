package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.util.StringUtils;

/** 把 P03 快照事实投影成质量评估用的来源钩子。 */
public final class P03QualityFactHooks {
    private P03QualityFactHooks() {}

    public static List<NodeQualityContext.OrganizeFactHook> from(CaseOrganizeSnapshot snap) {
        List<NodeQualityContext.OrganizeFactHook> hooks = new ArrayList<>();
        if (snap == null) {
            return hooks;
        }
        if (snap.getCaseFacts() != null) {
            for (CaseFact fact : snap.getCaseFacts()) {
                if (fact == null) {
                    continue;
                }
                List<String> sourceIds = sourceIds(fact);
                String text = StringUtils.hasText(fact.getProposition()) ? fact.getProposition() : fact.getFactId();
                if (!StringUtils.hasText(text) && sourceIds.isEmpty()) {
                    continue;
                }
                hooks.add(NodeQualityContext.OrganizeFactHook.builder()
                        .factType(fact.getSemanticType())
                        .text(text)
                        .sourceIds(sourceIds)
                        .build());
            }
        }
        if (!hooks.isEmpty()) {
            return hooks;
        }
        if (snap.getFacts() == null) {
            return hooks;
        }
        for (String text : snap.getFacts()) {
            if (!StringUtils.hasText(text)) {
                continue;
            }
            List<String> sourceIds = new ArrayList<>();
            String hint = locatorHint(text);
            if (StringUtils.hasText(hint)) {
                sourceIds.add(hint);
            } else if (text.contains("[用户陈述]")) {
                sourceIds.add("user-statement");
            }
            hooks.add(NodeQualityContext.OrganizeFactHook.builder()
                    .factType("CASE_FACT")
                    .text(text)
                    .sourceIds(sourceIds)
                    .build());
        }
        return hooks;
    }

    private static List<String> sourceIds(CaseFact fact) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (fact.getSourceRefs() != null) {
            for (SourceRef ref : fact.getSourceRefs()) {
                if (ref == null) {
                    continue;
                }
                if (StringUtils.hasText(ref.refId())) {
                    ids.add(ref.refId());
                } else if (StringUtils.hasText(ref.factId())) {
                    ids.add(ref.factId());
                } else if (StringUtils.hasText(ref.attachmentId())) {
                    ids.add(ref.attachmentId());
                }
            }
        }
        if (StringUtils.hasText(fact.getSourceLocator())) {
            ids.add(fact.getSourceLocator());
        }
        if (fact.getSourceMaterialFactIds() != null) {
            fact.getSourceMaterialFactIds().stream().filter(StringUtils::hasText).forEach(ids::add);
        }
        if (ids.isEmpty() && StringUtils.hasText(fact.getFactId())) {
            ids.add(fact.getFactId());
        }
        return new ArrayList<>(ids);
    }

    private static String locatorHint(String text) {
        int start = text.indexOf("[材料:");
        if (start < 0) {
            return "";
        }
        int end = text.indexOf(']', start);
        return end > start ? text.substring(start + 1, end) : "material";
    }
}
