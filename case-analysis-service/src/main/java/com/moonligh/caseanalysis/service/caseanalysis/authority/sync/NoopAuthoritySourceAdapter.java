package com.moonligh.caseanalysis.service.caseanalysis.authority.sync;

import java.util.List;
import org.springframework.stereotype.Component;

/** 默认空适配器：未配置 MCP 源时同步任务安全空跑。 */
@Component
public class NoopAuthoritySourceAdapter implements AuthoritySourceAdapter {

    @Override
    public List<AuthorityCatalogCandidate> fetchCandidates() {
        return List.of();
    }
}
