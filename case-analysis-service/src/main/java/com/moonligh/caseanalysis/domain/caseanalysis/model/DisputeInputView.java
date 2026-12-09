package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class DisputeInputView {
    private String causeName;
    private String causeCode;
    private Map<String, List<String>> parties; // plaintiffs/defendants/thirdParties
    private List<String> factBullets;  // "F01 text"
    private List<String> claimBullets; // "C01 text"
    private List<String> conflicts;    // human-readable lines
    /** 已激活场景能力包的结构化事实，如 CONTRACT.paymentPlan。 */
    private Map<String, Object> capabilityFacts;
    private Map<String, Object> rules; // maxDisputes, factBasisMaxChars, ...
}
