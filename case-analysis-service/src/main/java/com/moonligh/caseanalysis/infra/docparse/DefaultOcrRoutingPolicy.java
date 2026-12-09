package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;

/** 成本受控路由：仅模糊/低对比页要求跨引擎二读；表格/混排走对应 Prompt，不再默认双引擎。 */
public class DefaultOcrRoutingPolicy implements OcrRoutingPolicy {
    private final String primary;
    private final String fallback;

    public DefaultOcrRoutingPolicy(String primary, String fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public OcrRouteDecision decide(
            PageQualityProfile q,
            NativeTextQualityScorer.Quality nativeText,
            PageLayoutKind layout,
            PageRoute proposed) {
        List<String> reasons = new ArrayList<>();
        reasons.add("NATIVE_TEXT_" + (nativeText == null ? "EMPTY" : nativeText.name()));
        PageRoute route = proposed == null ? PageRoute.IMAGE : proposed;
        reasons.add("ROUTE_" + route.name());
        boolean poor = q != null
                && ((q.getBlurScore() != null && q.getBlurScore() < 80)
                        || (q.getContrastScore() != null && q.getContrastScore() < 0.23));
        boolean special = layout == PageLayoutKind.TABLE
                || layout == PageLayoutKind.FORM_RECEIPT
                || layout == PageLayoutKind.CHAT_SCREENSHOT
                || layout == PageLayoutKind.PHOTO_STAMP
                || layout == PageLayoutKind.MIXED;
        if (poor) {
            reasons.add("LOW_IMAGE_QUALITY");
        }
        if (special) {
            reasons.add("HIGH_RISK_LAYOUT_" + layout.name());
        }
        return OcrRouteDecision.builder()
                .route(route)
                .primaryEngine(primary)
                .fallbackEngine(fallback)
                .requireSecondRead(poor)
                .enablePreprocess(poor)
                .enableLayout(true)
                .enableTable(layout == PageLayoutKind.TABLE || layout == PageLayoutKind.FORM_RECEIPT)
                .enableSeal(layout == PageLayoutKind.PHOTO_STAMP)
                .reasons(List.copyOf(reasons))
                .build();
    }
}
