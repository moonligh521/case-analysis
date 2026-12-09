package com.moonligh.caseanalysis.analysis.execution;

import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorization;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorizationPort;
import com.moonligh.consult.framework.runtime.tools.ToolRequest;
import lombok.extern.log4j.Log4j2;

/** 工具收据旁路。失败不改变领域拒绝/放行。 */
@Log4j2
public final class CaseAnalysisToolPlatformAdapter {

    private final ToolAuthorizationPort tools;
    private final boolean writeEnabled;

    public CaseAnalysisToolPlatformAdapter(ToolAuthorizationPort tools, boolean writeEnabled) {
        this.tools = tools;
        this.writeEnabled = writeEnabled && tools != null;
    }

    public void record(ExecutionContext context, ToolRequest request, ToolAuthorization authorization) {
        if (!writeEnabled) {
            return;
        }
        try {
            tools.record(context, request, authorization);
        } catch (RuntimeException observationFailure) {
            log.warn("analysis tool observe failed: {}", observationFailure.getMessage());
        }
    }
}
