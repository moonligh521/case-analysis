package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** 可测评、可统计的链路问题主因。每次失败只标一个主因，附加信息写入 nodeRuns.meta。 */
public enum CaseAnalysisIssueCategory {
    OCR_QUALITY, FACT_EXTRACTION, FACT_CONFLICT, FACT_COMPLETENESS,
    CONTEXT_BUDGET, CONTEXT_COVERAGE, RETRIEVAL_QUALITY, TOOL_TRACE_MISMATCH,
    PROMPT_SCHEMA, MODEL_QUALITY, QUALITY_GATE, SYSTEM
}
