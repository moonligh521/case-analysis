package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;
import lombok.Data;

/** 旁路评测人工复核。 */
@Data
public class EvalHumanReviewReq extends RevisionedActionReq {

    @NotNull
    private Long runId;

    /** 分项分，key=维度 code */
    private Map<String, Object> scores;

    private BigDecimal total;

    private String comment;

    private String scorer;
}
