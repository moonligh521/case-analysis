package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 企业级案件事实底座：不以“原告/被告/诉请”限定全部场景。
 * 旧页面 DTO 可由该模型投影，后续前端应直接消费该模型。
 */
@Data
public class CaseKnowledgeGraph {
    private String caseId;
    private Long revision = 0L;
    private String userSummary;
    private String analysisGoal;
    private List<KnowledgeParty> parties = new ArrayList<>();
    private List<KnowledgeEvent> events = new ArrayList<>();
    private List<KnowledgeEvidence> evidence = new ArrayList<>();
    /**
     * 面向所有案由的、可追溯事实包。它与 events 的区别是：每个事实均保留来源、状态和
     * 完整性，不允许下游 Agent 把用户主张或推断升级为材料事实。
     */
    private List<EvidenceFact> facts = new ArrayList<>();
    private List<KnowledgeElement> legalElements = new ArrayList<>();
    private List<String> claims = new ArrayList<>();
    /** 与案情梳理共享的权威待核清单。 */
    private List<PendingCheck> pendingCheckItems = new ArrayList<>();

    /** @deprecated 由 pendingCheckItems 投影生成。 */
    private List<String> pendingChecks = new ArrayList<>();
    private List<String> capabilityCodes = new ArrayList<>();
    /** 场景能力包的结构化事实，如 CONTRACT.paymentPlan；通用 Agent 不解释该字段。 */
    private Map<String, Object> capabilityFacts = new LinkedHashMap<>();
    /** 各场景关键要素的覆盖情况，供编排、重试、评测和前端统一消费。 */
    private FactCompletenessReport completeness = new FactCompletenessReport();
    private boolean humanConfirmationRequired;
}
