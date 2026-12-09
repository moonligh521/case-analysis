package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 已确认附件的单一事实源；禁止从 LLM 文件名反向猜测。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachmentEvidenceRecord {

    private String attachmentId;
    private String fileName;
    private int confirmedVersion;
    /** CONFIRMED_FACTS_READY | CONFIRMED_NEEDS_REVIEW | OCR_FAILED | UNCONFIRMED */
    private String state;
    @Builder.Default
    private Set<String> factIds = new LinkedHashSet<>();
    @Builder.Default
    private List<PageRange> pageRanges = new ArrayList<>();
    private String documentType;
    @Builder.Default
    private List<String> consumedBy = new ArrayList<>();
    private String evidenceRole;
    /** Whether named parties in the attachment are verified to map to this case. */
    private String partyMappingStatus;
    /** Whether project/site in the attachment is verified to map to this contract. */
    private String projectMappingStatus;
    /** Permitted evidence uses; empty means it is not safe for a dispositive conclusion. */
    @Builder.Default
    private List<String> usableFor = new ArrayList<>();
    /** Explicitly forbidden upgrades, shown to P09/P11 and the UI. */
    @Builder.Default
    private List<String> prohibitedFor = new ArrayList<>();
    @Builder.Default
    private List<String> verificationGaps = new ArrayList<>();

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PageRange {
        private int from;
        private int to;
    }
}
