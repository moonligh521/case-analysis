package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value @Builder @Jacksonized
public class LegalFieldCandidate {
    String fieldId;
    LegalFieldType type;
    String rawValue;
    String normalizedValue;
    String correctedValue;
    int pageNo;
    BoundingBox bbox;
    String blockId;
    String engine;
    Double recognitionConfidence;
    Double validationConfidence;
    Double provenanceConfidence;
    Double trustedConfidence;
    TrustedStatus trustedStatus;
    ValidationStatus validationStatus;
    List<ValidationEvidence> evidence;
    boolean requiresReview;
}
