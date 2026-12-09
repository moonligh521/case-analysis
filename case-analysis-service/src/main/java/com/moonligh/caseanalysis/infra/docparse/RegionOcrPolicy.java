package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;

/**
 * 分区 OCR 准入与残缺回退策略（避免空白带误切 + 残缺合并丢正文）。
 */
public final class RegionOcrPolicy {

    private RegionOcrPolicy() {}

    /**
     * 尝试分区当且仅当 layoutAware && regionOcrEnabled，且：
     * <ul>
     *   <li>VL 给出 ≥2 框；或</li>
     *   <li>启发式开启且版面为 MIXED / UNKNOWN / 低置信（实际能否切开由 splitter 决定）</li>
     * </ul>
     * 残缺合并仍由 {@link #acceptPartialMerge} + 整页回退兜底。
     */
    public static boolean shouldTryRegionOcr(
            PageLayoutAnalyzer.Guess layout,
            List<PageLayoutVlAnalyzer.RegionBox> vlBoxes,
            OcrProperties props) {
        if (props == null || !props.isLayoutAwareEnabled() || !props.isRegionOcrEnabled()) {
            return false;
        }
        if (vlBoxes != null && vlBoxes.size() >= 2) {
            return true;
        }
        if (!props.isRegionOcrHeuristicEnabled() || layout == null) {
            return false;
        }
        if (layout.kind() == PageLayoutKind.MIXED || layout.kind() == PageLayoutKind.UNKNOWN) {
            return true;
        }
        return layout.confidence() < props.getLayoutMinConfidence();
    }

    /**
     * 任一分区失败时，默认不保留残缺合并（应整页 OCR），避免丢合同正文。
     *
     * @return true 表示可保留分区合并结果
     */
    public static boolean acceptPartialMerge(int usefulRegions, int totalRegions, OcrProperties props) {
        if (totalRegions <= 0 || usefulRegions <= 0) {
            return false;
        }
        if (usefulRegions >= totalRegions) {
            return true;
        }
        // 残缺：仅当显式关闭整页回退时才接受部分合并
        return props != null && !props.isRegionFallbackWholePage();
    }
}
