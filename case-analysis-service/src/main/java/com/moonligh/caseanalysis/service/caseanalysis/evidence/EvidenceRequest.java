package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import java.util.List;
import lombok.Data;

/** 节点按需取证请求；factIds 优先，query 为 RAG/MCP/Skill 的补充条件。 */
@Data
public class EvidenceRequest {
    private String sessionId;
    private String nodeCode;
    private String traceId;
    private List<String> factIds;
    private String query;
    private int limit = 5;
}
