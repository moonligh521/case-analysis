package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.util.CollectionUtils;

/**
 * 会话级检索复用：争议层命中写入 doc 后，成果/repair/取证优先复用，避免重复 MCP。
 */
public final class SessionRetrievalReuse {

    private SessionRetrievalReuse() {}

    public static boolean enabled(PkuLawProperties properties) {
        return properties == null || properties.isReuseDisputeRetrieval();
    }

    public static boolean hasCachedHits(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(doc.getStatuteHits()) || !CollectionUtils.isEmpty(doc.getCaseHits());
    }

    public static boolean shouldReuse(PkuLawProperties properties, CaseAnalysisSessionDocument doc) {
        return enabled(properties) && hasCachedHits(doc);
    }

    public static List<DocumentPanelItem> copyStatutes(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getStatuteHits() == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(doc.getStatuteHits());
    }

    public static List<DocumentPanelItem> copyCases(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getCaseHits() == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(doc.getCaseHits());
    }

    /** 成果双路 issue 扇出上限；与 caseQueryMaxDisputes 对齐。 */
    public static List<String> limitIssues(List<String> issues, PkuLawProperties properties) {
        if (issues == null || issues.isEmpty()) {
            return List.of();
        }
        int max = properties == null ? 3 : Math.max(1, properties.getCaseQueryMaxDisputes());
        if (issues.size() <= max) {
            return new ArrayList<>(issues);
        }
        return new ArrayList<>(issues.subList(0, max));
    }
}
