package com.moonligh.caseanalysis.domain.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import java.util.List;

public record FactCoverageItem(
        String factId,
        String elementId,
        EvidenceState state,
        List<EvidenceAnchor> anchors,
        String conflictGroup,
        String reasonCode) {

    public FactCoverageItem {
        anchors = anchors == null ? List.of() : List.copyOf(anchors);
        conflictGroup = conflictGroup == null ? "" : conflictGroup;
        reasonCode = reasonCode == null ? "" : reasonCode;
        state = state == null ? EvidenceState.MISSING : state;
    }
}
