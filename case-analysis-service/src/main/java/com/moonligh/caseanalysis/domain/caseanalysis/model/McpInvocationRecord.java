package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/** 会话内一次 MCP 工具调用的脱敏审计记录。 */
@Data
public class McpInvocationRecord {
    private String invocationId;
    private String retrievalRunId;
    private String planId;
    private String issueId;
    private String node;
    private String tool;
    private String endpoint;
    private Map<String, Object> argumentsSummary = new LinkedHashMap<>();
    private Integer queryChars;
    private Integer keywordCount;
    private Integer attempt;
    private String transportStatus;
    private Long elapsedMs;
    private Integer rawResultChars;
    private Integer parsedCount;
    private Integer acceptedCount;
    private List<String> rejectionCodes = new ArrayList<>();
    /** 兼容旧批次字段。 */
    private String statuteQuery;
    private String caseQuery;
    private Integer mcpCalls;
    private Integer statuteCandidates;
    private Integer caseCandidates;
    private String status;
    private LocalDateTime createdAt;
}
