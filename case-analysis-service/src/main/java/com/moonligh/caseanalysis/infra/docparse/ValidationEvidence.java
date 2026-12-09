package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value @Builder @Jacksonized
public class ValidationEvidence {
    String ruleCode;
    boolean passed;
    String message;
}
