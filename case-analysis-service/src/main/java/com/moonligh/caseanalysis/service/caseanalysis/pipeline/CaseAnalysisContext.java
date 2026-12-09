package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 案情分析流水线上下文（单次 run 使用）。
 * <p>三阶段与五成果+质检共用同一上下文，避免参数层层传递。
 */
@Data
public class CaseAnalysisContext {

    /** 会话 ID */
    private String sessionId;
    /** 当前会话文档（读写落库载体） */
    private CaseAnalysisSessionDocument doc;
    /** 同步阶段入参（仅 SyncStage 使用） */
    private SyncRunReq syncReq;
    /** 五成果聚合结果 */
    private CaseAnalysisResults results = new CaseAnalysisResults();
    /** 质检 Guard 输出 */
    private CaseGuardResult guard;
    /** 法条检索命中（成果生成与质检共用） */
    private List<DocumentPanelItem> statuteHits = new ArrayList<>();
    /** 类案检索命中 */
    private List<DocumentPanelItem> caseHits = new ArrayList<>();

    /** 非空时成果复合体只重跑该 Tab（单 Tab 再生成） */
    private Integer regenTabCode;
    /** 传给五成果 Agent 的统一载荷（含整理/争点/检索命中） */
    private Map<String, Object> resultPayload;
    /** 本次成果检索 runId */
    private String retrievalRunId;

    /** 各 Tab 生成失败原因（tabKey → message）。 */
    private Map<String, String> tabFailures = new LinkedHashMap<>();

    /** 各 Tab 执行结果（tabKey → TabExecutionResult），与 nodeRuns/resultsMeta 对齐。 */
    private Map<String, TabExecutionResult> tabExecutions = new LinkedHashMap<>();

    /**
     * P02 起全局墙钟预算（不含 P01）。由编排在 sync 成功后注入；成果分片 runner 读取 childBudget。
     */
    private com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget analysisRunBudget;
}
