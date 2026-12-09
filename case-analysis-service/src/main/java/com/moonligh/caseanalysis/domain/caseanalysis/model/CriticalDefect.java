package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 关键缺陷项（Task 1 stub；完整维度分在后续提交补齐）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CriticalDefect {

    private CriticalDefectCode code;
    private String severity;
    private String fieldPath;
    private String message;
    private List<String> sourceRefs;
    private String reRunHint;
}
