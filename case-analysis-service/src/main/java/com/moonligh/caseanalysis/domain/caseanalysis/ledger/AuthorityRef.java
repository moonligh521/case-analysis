package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Frozen, validated authority reference. Only VERIFIED rows may enter P05. */
@Data
public class AuthorityRef {
    public enum AuthorityType { NORMATIVE, CASE }
    public enum ValidationStatus { VERIFIED, UNRESOLVED, INVALID }
    /** 该依据对所引用命题的支持关系；默认未评估，显式 UNSUPPORTED 时 P11 阻断确定结论。 */
    public enum PropositionSupport { SUPPORTED, PARTIAL, UNSUPPORTED, NOT_ASSESSED }

    private String retrievalHitId;
    private String authorityId;
    private String jurisdiction;
    private String sourceTier;
    private String primaryLocator;
    private String sourceDocumentVersion;
    private String quotedTextDigest;
    private java.time.LocalDate effectiveFrom;
    private java.time.LocalDate effectiveTo;
    private Instant effectiveCheckedAt;
    private String retrievalSnapshotId;
    private String verifierReceiptId;
    /** Owning research question and issues; required for per-question audit and counter split. */
    private String rqId;
    private List<String> issueIds = new ArrayList<>();
    private AuthorityType authorityType;
    private String title;
    private String articleOrCaseNo;
    private String effectiveStatus;
    private String textAnchor;
    private ValidationStatus validationStatus = ValidationStatus.UNRESOLVED;
    private PropositionSupport propositionSupport = PropositionSupport.NOT_ASSESSED;
    private String sessionId;
    private String revision;
    private Instant createdAt;
    private List<SourceRef> sourceRefs = new ArrayList<>();
}
