package com.moonligh.caseanalysis.infra.docparse;

public interface OcrRoutingPolicy {
    OcrRouteDecision decide(PageQualityProfile quality, NativeTextQualityScorer.Quality nativeText,
            PageLayoutKind layout, PageRoute proposedRoute);
}
