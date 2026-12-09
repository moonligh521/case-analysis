package com.moonligh.caseanalysis.analysis;

import com.moonligh.caseanalysis.material.OcrRevision;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 缺来源即失败关闭，不用总结文字替代 OCR 区块。 */
public final class DefaultFactSourceCoverageGate implements FactSourceCoverageGate {

    @Override
    public GateResult validate(FactSummaryRevision summary, List<OcrRevision> ocrRevisions) {
        if (summary == null) {
            return GateResult.fail("SOURCE_MISSING", "summary missing");
        }
        Set<String> known = new HashSet<>();
        if (ocrRevisions != null) {
            for (OcrRevision revision : ocrRevisions) {
                if (revision != null && revision.revision() != null) {
                    known.add(revision.attachmentId() + ":" + revision.revision());
                }
            }
        }
        for (ConfirmedFact fact : summary.facts()) {
            if (!ConfirmedFact.CONFIRMED.equals(fact.status())) {
                continue;
            }
            if (fact.sources() == null || fact.sources().isEmpty()) {
                return GateResult.fail("SOURCE_MISSING", "fact " + fact.factId() + " has no source");
            }
            for (FactSourceAnchor source : fact.sources()) {
                if (source.attachmentId() == null || source.attachmentId().isBlank() || source.pageNo() <= 0) {
                    return GateResult.fail("SOURCE_MISSING", "fact " + fact.factId() + " missing attachment/page");
                }
                if (!known.isEmpty()
                        && !known.contains(source.attachmentId() + ":" + source.ocrRevision())) {
                    return GateResult.fail("SOURCE_MISSING", "fact " + fact.factId() + " ocr revision not in input");
                }
            }
        }
        return GateResult.pass();
    }
}
