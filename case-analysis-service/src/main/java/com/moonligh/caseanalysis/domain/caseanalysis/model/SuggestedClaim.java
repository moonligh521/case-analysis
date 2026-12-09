package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** AI / 材料建议的可选诉请；默认不进入下游主张，需人工采纳。 */
@Data
public class SuggestedClaim {
    private String suggestionId;
    private String text;
    /** AI_SUGGESTED / MATERIAL_SUGGESTED */
    private String source;
    /** 为什么建议；不能作为已授权请求。 */
    private String rationale;
    /** PENDING / ACCEPTED / REJECTED */
    private String status;
    private List<EvidenceAnchor> anchors = new ArrayList<>();
}
