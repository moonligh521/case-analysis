package com.moonligh.caseanalysis.domain.caseanalysis.support;

import com.moonligh.consult.framework.runtime.execution.PayloadDigest;
import java.util.List;

public record FactCoverageReport(
        String reportId,
        String revision,
        String snapshotId,
        List<FactCoverageItem> items,
        String canonicalHash) {

    public FactCoverageReport {
        items = items == null ? List.of() : List.copyOf(items);
        if (canonicalHash == null || canonicalHash.isBlank()) {
            canonicalHash = PayloadDigest.sha256(
                    revision,
                    snapshotId,
                    items.stream().map(FactCoverageItem::toString).reduce("", (left, right) -> left + "|" + right));
        }
    }
}
