package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/** 单 Tab 不可变生成稿 + 净化稿（展示层只读 sanitizedPayload）。 */
@Data
public class ResultTabRevision {

    private String revisionId;
    private String sessionId;
    private String tab;
    private int attempt;
    private String generatedAt;
    private String retrievalRunId;
    private Map<String, Object> rawPayload = new LinkedHashMap<>();
    private Map<String, Object> normalizedPayload = new LinkedHashMap<>();
    private Map<String, Object> sanitizedPayload = new LinkedHashMap<>();
    private List<String> sourceIds = new ArrayList<>();
    private List<Map<String, String>> violations = new ArrayList<>();
    /** SUCCEEDED | BLOCKED | FAILED_TECHNICAL | SUPERSEDED */
    private String outcome;
}
