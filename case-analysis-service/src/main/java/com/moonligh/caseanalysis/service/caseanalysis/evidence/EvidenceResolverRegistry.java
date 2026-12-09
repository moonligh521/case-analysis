package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** 统一路由 FactPack/RAG/MCP/Skill 解析器；未注册能力不会被模型宣称为已调用。 */
@Component
public class EvidenceResolverRegistry {
    private final List<EvidenceResolver> resolvers;
    public EvidenceResolverRegistry(List<EvidenceResolver> resolvers) { this.resolvers = resolvers; }
    public List<ToolEvidence> resolveAll(EvidenceRequest request) {
        List<ToolEvidence> out = new ArrayList<>();
        for (EvidenceResolver resolver : resolvers) out.addAll(resolver.resolve(request));
        return out;
    }
}
