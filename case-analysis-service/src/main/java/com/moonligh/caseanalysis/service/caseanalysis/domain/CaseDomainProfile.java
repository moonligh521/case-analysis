package com.moonligh.caseanalysis.service.caseanalysis.domain;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import java.util.List;

/** 场景能力包：承载该类案件的要件/缺口规则，主编排不感知具体案件类型。 */
public interface CaseDomainProfile {
    CaseDomainType type();
    boolean supports(CaseOrganizeSnapshot snapshot);
    void enrichOrganize(CaseOrganizeSnapshot snapshot);
    List<CaseElementSlot> buildElementSlots(CaseOrganizeSnapshot snapshot);
    String retrievalFocus();
}
