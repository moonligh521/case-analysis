package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 合同、附件和页面中不同名称的主体映射；未核验前不得用于证明付款条件。 */
@Data
public class PartyResolution {
    private String partyId;
    private String canonicalName;
    private String unifiedSocialCreditCode;
    private String role;
    /**
     * CONTRACT_PARTY | PROJECT_PARTY | ACTUAL_PERFORMER | AFFILIATE | UNKNOWN
     */
    private String relation = "UNKNOWN";
    /** PENDING_VERIFY | PROVEN | REJECTED */
    private String status;
    private List<String> aliases = new ArrayList<>();
    private List<String> evidenceIds = new ArrayList<>();
    /** 兼容历史字段：CONTRACT | PROJECT | INVOICE | DELIVERY | PAYMENT。 */
    private List<String> relationshipTypes = new ArrayList<>();
    private List<String> relationshipEvidenceIds = new ArrayList<>();
    private String confirmedBy;
    private LocalDateTime confirmedAt;
    private String confirmationNote;
}
