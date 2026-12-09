package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 一个案由要素的覆盖、缺失和建议动作。 */
@Data
public class FactCompletenessItem {
    private String key;
    private String status;
    private List<String> factIds = new ArrayList<>();
    private String action;
}
