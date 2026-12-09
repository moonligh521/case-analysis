package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value @Builder
public class OcrRouteDecision {
    PageRoute route;
    String primaryEngine;
    String fallbackEngine;
    boolean requireSecondRead;
    boolean enablePreprocess;
    boolean enableLayout;
    boolean enableTable;
    boolean enableSeal;
    List<String> reasons;
}
