package com.moonligh.caseanalysis.service.caseanalysis.dispute.profile;

/** 事实锚点：可追溯到 P03 事实或材料定位。 */
public record FactAnchor(
        String factId,
        String text,
        String sourceKind,
        String materialName,
        Integer pageNo) {}
