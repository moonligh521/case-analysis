package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** P11 定向修复任务；幂等键 (sessionId, auditRevisionId, defectCode, targetNode, attempt)。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaseAnalysisRepairJob {

    private String jobId;
    private String sessionId;
    private String guardRevisionId;
    /** 与 P11 auditRevisionId 对齐的冻结修订（修复不得换用新材料）。 */
    private String auditRevisionId;
    /** 缺陷码（CriticalDefectCode name），参与幂等键。 */
    private String defectCode;
    /** 目标节点（如 P03 / P09），参与幂等键。 */
    private String targetNode;
    /** 创建 plan 时冻结的输入 revision；修复只能消费此 revision。 */
    private String frozenInputRevision;
    /** 修复必须消费与 P11 相同的冻结证据快照。 */
    private String snapshotId;
    /** 创建 repair plan 时的输入摘要，防止旧 guard 驱动新结果。 */
    private String inputHash;
    @Builder.Default
    private List<String> issueIds = new ArrayList<>();
    private String factKey;
    @Builder.Default
    private List<Map<String, String>> targetPlan = new ArrayList<>();
    /** NONE | QUEUED | RUNNING | SUCCEEDED | MANUAL_REQUIRED | FAILED */
    private String status;
    private int attempt;
    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime heartbeatAt;
    private LocalDateTime finishedAt;
    private String parentNodeRunId;
    @Builder.Default
    private List<String> childRunIds = new ArrayList<>();
    private String errorCode;
    private String errorMessage;
    /** SYNC_REBUILD | CHILD_RUN | WAIT_CHILDREN | FINALIZE；用于解释 P11_REPAIR_FAILED。 */
    private String failurePhase;
    /** 受限诊断摘要，不保存材料原文或模型提示词。 */
    private String failureTrace;
    /** AUTO | MANUAL */
    private String repairKind;
    /** 自动重试上限；默认 1。 */
    private Integer attemptLimit;

    public static Map<String, String> planRow(String node, String reasonCode, String reason) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("node", node);
        row.put("reasonCode", reasonCode);
        row.put("reason", reason);
        return row;
    }
}
