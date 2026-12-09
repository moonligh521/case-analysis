package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 单一必需事实的闭环与材料诊断。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FactClosure {
    private String factKey;
    private FactClosureState state;
    private boolean requiredForAdmission;
    @Builder.Default
    private List<String> sourceIds = new ArrayList<>();
    @Builder.Default
    private List<String> materialArtifactIds = new ArrayList<>();
    @Builder.Default
    private List<String> pageRefs = new ArrayList<>();
    private EvidenceAvailability availability;
    @Builder.Default
    private List<String> diagnosticHits = new ArrayList<>();
    private String blockingReason;
    private String requiredMaterialHint;
    /** PROVEN / CLAIMED / TO_BE_VERIFIED 所需最低状态名。 */
    private String minAcceptableState;
}
