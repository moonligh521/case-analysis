package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 事实完整性报告：COMPLETE / PARTIAL / MISSING，永远不以“模型输出合法”替代业务完整。 */
@Data
public class FactCompletenessReport {
    private String profileCode = "GENERAL";
    private String overallStatus = "PARTIAL";
    private List<FactCompletenessItem> items = new ArrayList<>();
    private List<String> directedRetryHints = new ArrayList<>();
}
