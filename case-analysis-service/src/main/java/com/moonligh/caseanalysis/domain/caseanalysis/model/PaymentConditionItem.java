package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** A single contractual prerequisite for a payment milestone. */
@Data
public class PaymentConditionItem {
    /** Stable semantic code, e.g. INITIAL_ACCEPTANCE or UPSTREAM_PAYMENT. */
    private String code;
    /** Contract-language description retained for lawyer review. */
    private String description;
    /** PROVEN / UNPROVEN / UNKNOWN. */
    private String proofStatus;
    private List<String> evidenceFactIds = new ArrayList<>();
    private List<String> evidencePages = new ArrayList<>();
}
