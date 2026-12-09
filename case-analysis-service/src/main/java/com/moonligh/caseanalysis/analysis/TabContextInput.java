package com.moonligh.caseanalysis.analysis;

import java.util.List;
import java.util.Map;

/** 单 Tab 编译输入。字段名与规格 P06–P10 必带/禁止清单对应。 */
public record TabContextInput(String inputRevision, Map<String, String> fields) {

    public TabContextInput {
        fields = fields == null ? Map.of() : Map.copyOf(fields);
    }
}
