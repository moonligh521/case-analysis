package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** P03 单一准入决策：事实闭环与主体状态，不以分数替代。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class P03AdmissionDecision {
    private AdmissionStatus status;
    private AdmissionBlocker primaryBlocker;
    @Builder.Default
    private List<AdmissionBlocker> blockers = new ArrayList<>();
    @Builder.Default
    private List<FactClosure> requiredFacts = new ArrayList<>();
    private boolean canRunFullPipeline;
    private boolean canRunDiagnosticPipeline;
    /** FULL_DELIVERY | EVIDENCE_DIAGNOSTIC */
    private String pipelineMode;
    private String retryScope;
    private String readinessCode;
    private String message;
}
