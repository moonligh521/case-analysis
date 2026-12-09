package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import java.util.List;

/** 统一证据路由接口；未来自定义 RAG、案例 MCP、Skills 均以 ToolEvidence 返回。 */
public interface EvidenceResolver {
    String toolType();
    List<ToolEvidence> resolve(EvidenceRequest request);
}
