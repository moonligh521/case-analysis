package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 最小可审计事实单元。
 * value 是下游可消费的规范化值；quote/sourceLocator 留存回查证据，禁止只存模型摘要。
 */
@Data
public class EvidenceFact {
    private String id;
    /** 对应 CaseFact.caseFactId；旧投影可为空。 */
    private String caseFactId;
    private String type;
    private Object value;
    /** 无前缀命题；优先于从 value 文本剥离。 */
    private String proposition;
    private KnowledgeStatus status = KnowledgeStatus.MISSING;
    private String sourceType;
    private String sourceLocator;
    private String quote;
    private Double confidence;
    private List<String> conflictsWith = new ArrayList<>();
    /** 结构化证据引用；空列表表示尚无锚点。 */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef> evidenceRefs =
            new ArrayList<>();
    /** 冲突裁决结果：MATERIAL_WINS / USER_ASSERTION_WINS / HUMAN_CONFIRMATION_REQUIRED。 */
    private String resolution;
    /** 被裁决为非当前有效事实时置 true；保留原值和来源，禁止静默覆盖。 */
    private boolean superseded;
}
