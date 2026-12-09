package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 质检 Agent 输出快照。
 * <p>主链用于局部修正；旁路评测只读本快照，不回写成果。
 */
@Data
public class CaseGuardResult {

    /** 本 guard 实际审计的成果 revision；repair 后必须生成新值，禁止旧 guard 继续发布。 */
    private String auditRevisionId;

    /** 是否通过（无 BLOCK 即为 true；可有 PATCH/WARN） */
    private Boolean passed;

    /**
     * PASSED / PASSED_WITH_WARNINGS / COMPLETED_WITH_REVIEW / FAILED / BLOCKED
     */
    private String status;

    /** BLOCKED 时的定向重跑计划：[{node, reason}] */
    private List<java.util.Map<String, String>> rerunPlan = new ArrayList<>();

    /** 质检问题列表（兼容模型输出的字符串数组） */
    private List<String> issues = new ArrayList<>();

    /** 结构化问题（代码侧写入；模型可不输出） */
    private List<CaseGuardIssue> issueItems = new ArrayList<>();

    /** 净化后的成果快照（空块表示不覆盖该块；全空且原成果非空将被拒绝） */
    private CaseAnalysisResults purifiedResults;

    /**
     * 模型/Jackson 可能给出不可变 List；门禁写 issue 前必须可变，否则会 UnsupportedOperationException。
     */
    public void ensureMutableIssueLists() {
        issues = issues == null ? new ArrayList<>() : new ArrayList<>(issues);
        issueItems = issueItems == null ? new ArrayList<>() : new ArrayList<>(issueItems);
    }
}
