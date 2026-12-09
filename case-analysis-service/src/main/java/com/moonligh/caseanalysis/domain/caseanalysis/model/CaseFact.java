package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 案件级事实主数据。字符串 {@link CaseOrganizeSnapshot#getFacts()} 仅为兼容投影。
 */
@Data
public class CaseFact {
    private String sessionId;
    private String factId;
    private String caseFactId;
    private String subject;
    private String predicate;
    private String object;
    private String time;
    private java.math.BigDecimal amount;
    private String unit;
    private java.time.Instant createdAt;
    private String revision;
    /** PARTY | CONTRACT | PAYMENT | ACCEPTANCE | BREACH | CASE_FACT | CLAIM | OTHER */
    private String semanticType;
    /** 不含来源前缀的命题正文 */
    private String proposition;
    /** 生产 material fact 的结构化 payload，用于数值和关系确定性校验。 */
    private java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
    /** CLAIMED | PENDING_VERIFY | PROVEN | REJECTED | CONFLICTING | INFERRED */
    private String status;
    /** Canonical provenance state used by P03 ledgers. */
    private com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState informationState;
    private List<String> evidenceIds = new ArrayList<>();
    private List<String> sourceMaterialFactIds = new ArrayList<>();
    private List<CaseFactEvidenceRef> evidenceRefs = new ArrayList<>();
    private List<SourceRef> sourceRefs = new ArrayList<>();
    /** Stable source/normalized-anchor keys used to merge frozen facts with lawyer resolutions. */
    private List<String> associationKeys = new ArrayList<>();
    private String conflictGroupId;
    private String factRevision;
    private Integer displayOrder;
    private boolean requiredForAdmission;
    /** PLAINTIFF | DEFENDANT | THIRD_PARTY | UNKNOWN */
    private String owner;
    /** USER_ASSERTION | MATERIAL | ORGANIZE | AI */
    private String sourceType;
    /** fileName:p.N 兼容定位串 */
    private String sourceLocator;
}
