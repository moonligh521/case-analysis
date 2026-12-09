package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeEvent;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeParty;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseFactBridge;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CompletenessPendingMapper;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckLimiter;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckMerger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;

/** 迁移投影器：当前 P03 输出进入统一知识图谱，前端切换后可废弃旧 DTO。 */
@Component
public class CaseKnowledgeProjector {
    private static final Pattern MATERIAL_LOCATOR = Pattern.compile(
            "^\\[材料:([^\\]·]+?)(?:\\s*[·.]\\s*p\\.(\\d+))?\\]");

    private final FactCompletenessProfiler completenessProfiler;
    private final FactConflictResolver conflictResolver;
    private final CompletenessPendingMapper completenessPendingMapper;

    @Autowired
    public CaseKnowledgeProjector(
            FactCompletenessProfiler completenessProfiler,
            FactConflictResolver conflictResolver,
            CompletenessPendingMapper completenessPendingMapper) {
        this.completenessProfiler = completenessProfiler;
        this.conflictResolver = conflictResolver;
        this.completenessPendingMapper =
                completenessPendingMapper == null ? new CompletenessPendingMapper() : completenessPendingMapper;
    }

    /** 保持轻量单元测试与离线投影的构造方式兼容。 */
    public CaseKnowledgeProjector(FactCompletenessProfiler completenessProfiler) {
        this(completenessProfiler, new FactConflictResolver(), new CompletenessPendingMapper());
    }

    public CaseKnowledgeProjector(FactCompletenessProfiler completenessProfiler, FactConflictResolver conflictResolver) {
        this(completenessProfiler, conflictResolver, new CompletenessPendingMapper());
    }

    public CaseKnowledgeGraph project(String caseId, CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.setCaseId(caseId);
        graph.setUserSummary(sync == null ? null : sync.getSummary());
        graph.setAnalysisGoal(sync == null ? null : sync.getAnalysisFocus());
        if (organize == null) return graph;
        CaseFactBridge.ensureCaseFacts(organize);
        addParties(graph, organize.getPlaintiffs(), "PLAINTIFF");
        addParties(graph, organize.getDefendants(), "DEFENDANT");
        addParties(graph, organize.getThirdParties(), "THIRD_PARTY");
        int index = 1;
        List<CaseFact> caseFacts = organize.getCaseFacts() == null ? List.of() : organize.getCaseFacts();
        if (!caseFacts.isEmpty()) {
            for (CaseFact cf : caseFacts) {
                if (cf == null || !StringUtils.hasText(cf.getProposition())) {
                    continue;
                }
                String display = CaseFactBridge.toCompatString(cf);
                KnowledgeStatus status = statusFromCaseFact(cf);
                String locator = resolveSourceLocator(cf);
                String sourceType = cf.getSourceType() == null ? "ORGANIZE" : cf.getSourceType();
                KnowledgeEvent event = new KnowledgeEvent();
                event.setId("E" + index++);
                event.setEventType("FACT");
                event.setDescription(display);
                event.setStatus(status);
                graph.getEvents().add(event);
                EvidenceFact main = fact(
                        StringUtils.hasText(cf.getCaseFactId()) ? cf.getCaseFactId() : ("F" + index),
                        "CASE_FACT",
                        display,
                        status,
                        sourceType,
                        locator);
                enrichFromCaseFact(main, cf);
                graph.getFacts().add(main);
                for (String typed : classifyFacts(cf.getProposition())) {
                    EvidenceFact typedFact = fact(
                            main.getId() + "_" + typed,
                            typed,
                            display,
                            status,
                            sourceType,
                            locator);
                    enrichFromCaseFact(typedFact, cf);
                    graph.getFacts().add(typedFact);
                }
            }
        } else {
            for (String fact : organize.getFacts() == null ? java.util.List.<String>of() : organize.getFacts()) {
                KnowledgeEvent event = new KnowledgeEvent();
                event.setId("E" + index++);
                event.setEventType("FACT");
                event.setDescription(fact);
                KnowledgeStatus status = statusForFact(fact);
                String locator = sourceLocator(fact);
                event.setStatus(status);
                graph.getEvents().add(event);
                graph.getFacts().add(fact("F" + index, "CASE_FACT", fact,
                        status, sourceType(fact), locator));
                for (String typed : classifyFacts(fact)) {
                    graph.getFacts().add(fact("F" + index + "_" + typed, typed, fact,
                            status, sourceType(fact), locator));
                }
            }
        }
        graph.setClaims(new ArrayList<>(organize.getClaims() == null ? java.util.List.of() : organize.getClaims()));
        int claimIndex = 1;
        for (String claim : graph.getClaims()) {
            graph.getFacts().add(fact("C" + claimIndex++, "CLAIM", claim,
                    KnowledgeStatus.CLAIMED, "USER_OR_ORGANIZE", null));
        }
        for (KnowledgeParty party : graph.getParties()) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("name", party.getName());
            value.put("roles", party.getRoles());
            // 主体名称投影不得自动 CONFIRMED；待核验前仅 CLAIMED
            graph.getFacts().add(fact("P" + party.getId(), "PARTY", value,
                    KnowledgeStatus.CLAIMED, "ORGANIZE", null));
        }
        graph.setPendingCheckItems(new ArrayList<>(
                organize.getPendingCheckItems() == null ? java.util.List.of() : organize.getPendingCheckItems()));
        PendingCheckMerger.normalizeSnapshot(organize);
        graph.setPendingChecks(new ArrayList<>(organize.getPendingChecks()));
        if (organize.getPaymentPhases() != null && !organize.getPaymentPhases().isEmpty()) {
            LinkedHashMap<String, Object> contractFacts = new LinkedHashMap<>();
            contractFacts.put("paymentPlanStatus", "EXTRACTED");
            contractFacts.put("paymentPhases", new ArrayList<ContractPaymentPhase>(organize.getPaymentPhases()));
            graph.getCapabilityFacts().put("CONTRACT", contractFacts);
            int phaseIndex = 1;
            for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
                if (phase == null) continue;
                graph.getFacts().add(fact("PAY" + phaseIndex++, "CONTRACT_PAYMENT_PHASE", phase,
                        statusOf(phase.getStatus()), "CONTRACT_MATERIAL", phase.getSource()));
            }
        }
        graph.setCompleteness(completenessProfiler.profile(organize.getCauseOfAction(), graph.getFacts()));
        conflictResolver.resolve(graph);
        List<PendingCheck> completenessItems = completenessPendingMapper.map(
                graph.getCompleteness(),
                organize.getFacts(),
                organize.getPaymentPhases(),
                organize.getPendingCheckItems());
        List<PendingCheck> merged = PendingCheckMerger.merge(graph.getPendingCheckItems(), completenessItems);
        organize.setPendingCheckItems(merged);
        PendingCheckLimiter.limitForDisplayAndDownstream(organize);
        PendingCheckMerger.normalizeSnapshot(organize);
        graph.setPendingCheckItems(new ArrayList<>(organize.getPendingCheckItems()));
        graph.setPendingChecks(new ArrayList<>(organize.getPendingChecks()));
        graph.setHumanConfirmationRequired(computeHumanConfirmationRequired(organize, graph));
        graph.setRevision(computeRevision(caseId, sync, organize, graph));
        return graph;
    }

    /** 准入决策写入 organize 后刷新人工确认与图谱版本。 */
    public void refreshAdmissionMeta(
            CaseKnowledgeGraph graph, CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        if (graph == null || organize == null) {
            return;
        }
        graph.setHumanConfirmationRequired(computeHumanConfirmationRequired(organize, graph));
        graph.setRevision(computeRevision(graph.getCaseId(), sync, organize, graph));
    }

    private static boolean computeHumanConfirmationRequired(CaseOrganizeSnapshot organize, CaseKnowledgeGraph graph) {
        P03AdmissionDecision admission = organize.getAdmissionDecision();
        if (admission != null && !admission.isCanRunFullPipeline()) {
            return true;
        }
        if (Boolean.FALSE.equals(organize.getCanRunDownstream())) {
            return true;
        }
        if (graph.getPendingCheckItems() != null) {
            for (PendingCheck check : graph.getPendingCheckItems()) {
                if (check == null) continue;
                if (check.getStatus() == null || "PENDING".equalsIgnoreCase(check.getStatus())) {
                    return true;
                }
            }
        }
        return graph.getFacts().stream().anyMatch(f ->
                f != null && (f.getStatus() == KnowledgeStatus.PENDING_VERIFY
                        || f.getStatus() == KnowledgeStatus.CONFLICTED
                        || f.getStatus() == KnowledgeStatus.MISSING));
    }

    private static long computeRevision(
            String caseId, CaseSyncSnapshot sync, CaseOrganizeSnapshot organize, CaseKnowledgeGraph graph) {
        int hash = Objects.hash(
                caseId,
                sync == null ? null : sync.getAttachmentDigest(),
                organize.getCauseOfAction(),
                organize.getReadinessCode(),
                organize.getPipelineMode(),
                organize.getCanRunDownstream(),
                organize.getAdmissionDecision() == null || organize.getAdmissionDecision().getStatus() == null
                        ? null
                        : organize.getAdmissionDecision().getStatus().name(),
                graph.getPendingCheckItems() == null ? 0 : graph.getPendingCheckItems().size(),
                graph.getFacts() == null ? 0 : graph.getFacts().size(),
                Boolean.valueOf(graph.isHumanConfirmationRequired()));
        return Integer.toUnsignedLong(hash);
    }

    private static EvidenceFact fact(String id, String type, Object value, KnowledgeStatus status,
            String sourceType, String sourceLocator) {
        EvidenceFact fact = new EvidenceFact();
        fact.setId(id); fact.setType(type); fact.setValue(value); fact.setStatus(status);
        fact.setSourceType(sourceType); fact.setSourceLocator(sourceLocator);
        fact.setConfidence(status == KnowledgeStatus.CONFIRMED ? 1D : 0.6D);
        return fact;
    }

    private static KnowledgeStatus statusOf(String raw) {
        if (raw == null) return KnowledgeStatus.CLAIMED;
        try { return KnowledgeStatus.valueOf(raw.toUpperCase()); }
        catch (IllegalArgumentException ignored) {
            if ("TO_VERIFY".equalsIgnoreCase(raw) || "PENDING".equalsIgnoreCase(raw)) {
                return KnowledgeStatus.PENDING_VERIFY;
            }
            return KnowledgeStatus.CLAIMED;
        }
    }

    private static String sourceType(String text) {
        if (text != null && text.startsWith("[用户")) return "USER_ASSERTION";
        return text != null && (text.startsWith("[材料") || text.startsWith("[文件")) ? "MATERIAL" : "ORGANIZE";
    }

    /**
     * 材料来源 ≠ 法律事实已证明。无 VERIFIED DIRECT_PROOF 时材料事实只能 PENDING_VERIFY。
     */
    static KnowledgeStatus statusForFact(String text) {
        if (text != null && text.startsWith("[用户")) return KnowledgeStatus.CLAIMED;
        if (text != null && (text.startsWith("[材料") || text.startsWith("[文件"))) {
            return KnowledgeStatus.PENDING_VERIFY;
        }
        return KnowledgeStatus.INFERRED;
    }

    static KnowledgeStatus statusFromCaseFact(CaseFact cf) {
        String raw = CaseFactBridge.graphStatus(cf);
        if ("PROVEN".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.CONFIRMED;
        }
        if ("MATERIAL_SUPPORTED".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.MATERIAL_SUPPORTED;
        }
        if ("CLAIMED".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.CLAIMED;
        }
        if ("CONFLICTING".equalsIgnoreCase(raw) || "CONFLICTED".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.CONFLICTED;
        }
        if ("PENDING_VERIFY".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.PENDING_VERIFY;
        }
        if ("REJECTED".equalsIgnoreCase(raw)) {
            return KnowledgeStatus.MISSING;
        }
        try {
            return KnowledgeStatus.valueOf(raw.toUpperCase());
        } catch (Exception e) {
            return KnowledgeStatus.INFERRED;
        }
    }

    static String resolveSourceLocator(CaseFact cf) {
        if (cf == null) {
            return null;
        }
        if (StringUtils.hasText(cf.getSourceLocator()) && !"file".equals(cf.getSourceLocator())) {
            return cf.getSourceLocator();
        }
        if (cf.getEvidenceRefs() != null) {
            for (CaseFactEvidenceRef ref : cf.getEvidenceRefs()) {
                if (ref == null || !StringUtils.hasText(ref.getFileName())) {
                    continue;
                }
                return ref.getPageNo() == null ? ref.getFileName().trim() : ref.getFileName().trim() + ":p." + ref.getPageNo();
            }
        }
        return cf.getSourceLocator();
    }

    private static void enrichFromCaseFact(EvidenceFact fact, CaseFact cf) {
        if (fact == null || cf == null) {
            return;
        }
        fact.setCaseFactId(cf.getCaseFactId());
        fact.setProposition(cf.getProposition());
        if (!StringUtils.hasText(fact.getSourceLocator())) {
            fact.setSourceLocator(resolveSourceLocator(cf));
        }
        if (cf.getEvidenceRefs() != null && !cf.getEvidenceRefs().isEmpty()) {
            fact.setEvidenceRefs(new ArrayList<>(cf.getEvidenceRefs()));
            CaseFactEvidenceRef first = cf.getEvidenceRefs().get(0);
            if (first != null && StringUtils.hasText(first.getQuote())) {
                fact.setQuote(first.getQuote());
            }
        }
    }

    static String sourceLocator(String text) {
        if (text == null) return null;
        Matcher m = MATERIAL_LOCATOR.matcher(text);
        if (!m.find()) {
            if (text.startsWith("[文件")) {
                return "file";
            }
            return null;
        }
        String file = m.group(1) == null ? null : m.group(1).trim();
        String page = m.group(2);
        if (file == null || file.isBlank()) return null;
        return page == null || page.isBlank() ? file : file + ":p." + page;
    }

    /** 只做保守分类；无法确定时保留 CASE_FACT，绝不凭关键词编造事实内容。 */
    private static java.util.Set<String> classifyFacts(String fact) {
        String value = fact == null ? "" : fact;
        java.util.Set<String> types = new java.util.LinkedHashSet<>();
        if (value.contains("合同价") || value.contains("合同总价") || value.contains("价款")) types.add("CONTRACT_PRICE");
        if (value.contains("签订") || value.contains("采购") || value.contains("合同")) types.add("CONTRACT_SUBJECT");
        if (value.contains("交付") || value.contains("到货") || value.contains("验收") || value.contains("开票")) types.add("CONTRACT_PERFORMANCE");
        if (value.contains("逾期") || value.contains("欠款") || value.contains("未付款") || value.contains("违约")) types.add("CONTRACT_BREACH");
        if (value.contains("侵权") || value.contains("碰撞") || value.contains("伤害")) types.add("TORT_ACT");
        if (value.contains("雇主") || value.contains("用人单位") || value.contains("管理人") || value.contains("生产者") || value.contains("车主")) types.add("TORT_LIABLE_SUBJECT");
        if (value.contains("医疗费") || value.contains("误工") || value.contains("护理") || value.contains("维修费") || value.contains("票据") || value.contains("发票")) types.add("TORT_DAMAGE_BASIS");
        if (value.contains("诉讼时效") || value.contains("起诉") || value.contains("知悉") || value.contains("发现损害")) types.add("TORT_LIMITATION");
        if (value.contains("损失") || value.contains("医疗") || value.contains("伤残")) types.add("TORT_DAMAGE");
        if (value.contains("因果") || value.contains("导致") || value.contains("造成")) types.add("TORT_CAUSATION");
        if (value.contains("过错") || value.contains("过失") || value.contains("免责") || value.contains("责任比例")) types.add("TORT_FAULT");
        return types;
    }

    private static void addParties(CaseKnowledgeGraph graph, java.util.List<String> names, String role) {
        if (names == null) return;
        for (String name : names) {
            if (name == null || name.isBlank()) continue;
            KnowledgeParty party = new KnowledgeParty();
            party.setId("P" + (graph.getParties().size() + 1));
            party.setName(name.trim());
            party.setRoles(java.util.List.of(role));
            graph.getParties().add(party);
        }
    }
}
