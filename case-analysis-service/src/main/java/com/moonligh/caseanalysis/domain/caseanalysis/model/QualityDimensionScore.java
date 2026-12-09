package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 节点质量单维度得分。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QualityDimensionScore {

    private String code;
    private int maxScore;
    private int actualScore;
    private String reason;
    private List<String> evidenceRefs;
}
