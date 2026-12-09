package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.analysis.execution.ExecutionDigests;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 复用 MCP 脱敏规则，把工具调用归属到当前 run/span。 */
@Component
public class ToolInvocationObserver {

    private final JdbcExecutionFactRepository repository;
    private final ExecutionTraceScope traceScope;
    private final ObjectMapper objectMapper;

    public ToolInvocationObserver(
            JdbcExecutionFactRepository repository,
            ExecutionTraceScope traceScope,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.traceScope = traceScope;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
    }

    public void observe(List<McpInvocationRecord> records) {
        if (records == null || records.isEmpty() || traceScope == null || !traceScope.writeEnabled()) {
            return;
        }
        ExecutionTraceScope.Handle handle = traceScope.current();
        if (!StringUtils.hasText(handle.runId())) {
            return;
        }
        for (McpInvocationRecord record : records) {
            if (record == null) {
                continue;
            }
            String argsJson = writeJson(record.getArgumentsSummary());
            repository.insertTool(
                    StringUtils.hasText(record.getInvocationId())
                            ? record.getInvocationId()
                            : java.util.UUID.randomUUID().toString().replace("-", ""),
                    handle.runId(),
                    handle.spanId(),
                    handle.tenantId(),
                    handle.sessionId(),
                    StringUtils.hasText(record.getNode()) ? record.getNode() : null,
                    record.getEndpoint(),
                    record.getTool(),
                    record.getEndpoint(),
                    ExecutionDigests.sha256Hex(argsJson),
                    ExecutionDigests.sha256Hex(String.valueOf(record.getRawResultChars())),
                    argsJson,
                    record.getTransportStatus(),
                    record.getElapsedMs(),
                    record.getParsedCount(),
                    record.getAcceptedCount(),
                    null,
                    null);
        }
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }
}
