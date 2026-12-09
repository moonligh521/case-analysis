package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 场景要件槽位：把事实、证据线索与后续分析影响固定到同一法律要件。 */
@Data
public class CaseElementSlot {
    /** Stable canonical element code. */
    private String code;
    /** 场景类型，如 CONTRACT / TORT。 */
    private String domain;
    /** 要件名称。 */
    private String name;
    /** CONFIRMED / CLUE / MISSING。 */
    private String status;
    /** 命中的事实片段（保留来源标签）。 */
    private List<String> factRefs = new ArrayList<>();
    /** 对争点、检索或结论的影响。 */
    private String impact;
}
