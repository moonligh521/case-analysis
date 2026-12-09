package com.moonligh.caseanalysis.infra.docparse;

import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value
@Builder
@Jacksonized
public class AppliedTransform {
    String code;
    Map<String, Object> parameters;
    String reason;
}
