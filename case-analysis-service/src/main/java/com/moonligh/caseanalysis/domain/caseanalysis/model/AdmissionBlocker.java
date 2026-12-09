package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.EvidenceAvailability;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 结构化准入阻断项。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdmissionBlocker {
    /** FACT_MISSING / FACT_NOT_EXTRACTED / OCR_UNREADABLE / PARTY_PENDING / CONFLICTING / FAILED_SCORE */
    private String code;
    private String factKey;
    private EvidenceAvailability availability;
    private String recommendedAction;
    @Builder.Default
    private List<String> sourceIds = new ArrayList<>();
    private String message;
}
