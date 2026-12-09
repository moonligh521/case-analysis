package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import java.util.List;
import lombok.Builder;
import lombok.Value;

/** 外部能力实际返回的可引用证据，也是 RAG/MCP/Skill 声明的审计凭据。 */
@Value
@Builder
public class ToolEvidence {
    String traceId;
    String nodeCode;
    String toolType; // FACT_PACK | RAG | MCP | SKILL
    String toolName;
    String sourceId;
    String locator;
    String quote;
    List<String> factIds;
    Double score;
}
