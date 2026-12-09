package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 材料补证任务：按主体/验收/付款/催款违约/发票交付拆分，禁止汇成一条模糊任务。
 */
@Data
public class EvidenceSupplementTask {
    private String taskId;
    private String sessionId;
    /** PARTY_IDENTITY | ACCEPTANCE | PAYMENT | BREACH_DEMAND | INVOICE_DELIVERY */
    private String category;
    private String priority = "P0";
    private List<String> requiredDocuments = new ArrayList<>();
    private List<String> affectedFactIds = new ArrayList<>();
    private List<String> affectedPaymentPhases = new ArrayList<>();
    private String blockingNode = "P03";
    /** PENDING | SUPERSEDED | RESOLVED | REQUESTED */
    private String status = "PENDING";
    private List<String> evidenceIds = new ArrayList<>();
    private String message;
    private String owner;
    private String dueRule;
    private String factRevision;
    /** 无法绑定事实/付款期时的显式原因，禁止静默空数组。 */
    private String unresolvedBindingReason;
    private String completionRevision;
    private Instant createdAt = Instant.now();
    private Instant resolvedAt;
}
