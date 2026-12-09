package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 设计名 {@code CitationExactMatchGate}：门面委托既有 {@link CitationExactHitGate}。
 * 引用不在冻结检索命中中即删除。
 */
@Component
public class CitationExactMatchGate {

    private final CitationExactHitGate delegate;

    public CitationExactMatchGate(CitationExactHitGate delegate) {
        this.delegate = delegate;
    }

    public void enforce(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            CaseGuardResult guard) {
        delegate.enforce(results, statuteHits, caseHits, guard);
    }

    public CitationResolutionService.Resolution trimToHits(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        return delegate.trimToHits(results, statuteHits, caseHits);
    }
}
