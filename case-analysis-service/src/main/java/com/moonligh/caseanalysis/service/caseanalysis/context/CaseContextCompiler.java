package com.moonligh.caseanalysis.service.caseanalysis.context;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.rag.RetrievalBudget;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentLedgerResolver;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentConsumptionLedger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ClaimLedgerSummaryBuilder;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPlanConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjector;
import com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 将会话中的完整事实库编译为节点专属、可审计、受预算约束的上下文。
 * 完整材料和知识图谱保留在存储层，禁止整包序列化给 LLM。
 */
@Component
public class CaseContextCompiler {

    /** 当前接入模型单次输入硬上限 14000，保留 prompt/schema/重试空间。 */
    static final int MODEL_LIMIT = 14_000;
    /** 9000 总上限中为 system prompt/schema/输出预留空间后的业务上下文预算。 */
    static final int BUSINESS_BUDGET = 5_000;
    static final int MAX_FACTS = 24;
    static final int MAX_RESULT_FACTS = 16;
    static final int MAX_DISPUTES = 8;
    static final int TEXT_LIMIT = 680;
    static final int RESULT_TEXT_LIMIT = 240;
    static final int RESULT_RETRIEVAL_TEXT = 200;
    static final int RESULT_STATUTE_KEEP = RetrievalBudget.DISPUTE_STATUTE_KEEP;
    static final int RESULT_CASE_KEEP = RetrievalBudget.DISPUTE_CASE_KEEP;
    static final int AUDIT_TITLE_LIMIT = 80;

    private final ObjectMapper objectMapper;
    private final FactRelevanceRanker factRelevanceRanker;
    private final AttachmentLedgerResolver ledgerResolver;

    public CaseContextCompiler(ObjectMapper objectMapper) {
        this(objectMapper, new FactRelevanceRanker(), null);
    }
    @Autowired
    public CaseContextCompiler(
            ObjectMapper objectMapper, FactRelevanceRanker factRelevanceRanker, AttachmentLedgerResolver ledgerResolver) {
        this.objectMapper = objectMapper;
        this.factRelevanceRanker = factRelevanceRanker;
        this.ledgerResolver = ledgerResolver == null ? new AttachmentLedgerResolver(new com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties()) : ledgerResolver;
    }

    /** P04：保留编号事实、诉请、付款计划和完整性摘要，绝不注入 graph.facts。 */
    public CompiledNodeContext compileP04(CaseAnalysisSessionDocument doc, DisputeInputView view) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contextVersion", "P04-CONTEXT-V1");
        payload.put("causeName", view.getCauseName());
        payload.put("causeCode", view.getCauseCode());
        payload.put("parties", view.getParties());
        Map<String, Object> claimSummary = new ClaimLedgerSummaryBuilder().build(doc);
        if (claimSummary != null && !claimSummary.isEmpty()) {
            payload.put("claimLedgerSummary", claimSummary);
            payload.put("ledgerSafetyRule", "claimLedgerSummary 由服务端生成；claimedAmount 是主张，provenDueAmount 才是已证实到期金额。"
                    + "PENDING_VERIFY/UNPROVEN 只能写待核风险，不得写应支付、已逾期或当然支持。"
                    + "paymentPhases 已含逐期金额/条件，禁止再写「分四期明细未提供」。");
        } else {
            payload.put("paymentLedgerSummary", PaymentPlanConsistencyGate.ledgerSummary(doc == null ? null : doc.getOrganize()));
            payload.put("paymentLedgerRule", "paymentLedgerSummary 已记载各期金额/比例/触发条件；禁止再写「分四期明细未提供」。条件成就与否仍待核验。");
            payload.put("claimLedger", doc == null || doc.getClaimLedger() == null ? List.of() : doc.getClaimLedger());
            payload.put("partyResolutions", doc == null || doc.getPartyResolutions() == null ? List.of() : doc.getPartyResolutions());
            payload.put("factLedger", doc == null || doc.getFactLedger() == null ? List.of() : doc.getFactLedger());
            payload.put("ledgerSafetyRule", "claimedAmount 是用户主张；仅 provenAmount 可作为已证实到期金额。PENDING_VERIFY/UNPROVEN 主体、事实或付款条件只能写为待核风险和补证建议，不得写为应支付、已逾期或当然支持。");
        }
        payload.put("factBullets", factRelevanceRanker.rank("P04", capLines(view.getFactBullets(), MAX_FACTS), MAX_FACTS));
        payload.put("claimBullets", capLines(view.getClaimBullets(), 8));
        payload.put("conflicts", capLines(view.getConflicts(), 8));
        payload.put("paymentPlan", paymentPlanForContext(doc == null ? null : doc.getOrganize(), 72));
        payload.put("paymentPlanRule", "paymentPlan 为期次骨架（金额/状态/条件码）；条款原文在服务端账本，按 phase 取证，禁止推定缺失期次。");
        payload.put("factCompleteness", completeness(doc));
        payload.put("rules", view.getRules());
        payload.put("evidenceResolverHint", Map.of(
                "available", true,
                "instruction", "需要原文时输出 factId 或条款号，由后续节点按需取证；不得假设未入参材料内容。"));
        return finish(doc, "P04", payload, size(view.getFactBullets(), null), 0);
    }

    /** P06-P10：只序列化当前 IssueConclusion 的封闭投影上下文。 */
    public CompiledNodeContext compileResult(String nodeCode, CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx == null ? null : ctx.getDoc();
        IssueConclusionProjectionContext projection = IssueConclusionProjectionContext.from(doc);
        projection.setEvidenceMatrix(new EvidenceMatrixProjector().project(projection));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contextVersion", nodeCode + "-ISSUE-CONCLUSION-PROJECTION-V1");
        payload.put("sessionId", projection.getSessionId());
        payload.put("issueRevision", projection.getIssueRevision());
        payload.put("issues", projection.getIssues().stream().map(row -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("issueId", row.getIssueId());
            item.put("title", row.getTitle());
            item.put("elementIds", row.getElementIds());
            item.put("sourceRefs", row.getSourceRefs());
            return item;
        }).toList());
        payload.put("issueConclusions", projection.getIssueConclusions());
        payload.put("verifiedAuthorityRefs", projection.getVerifiedAuthorityRefs().stream().map(row -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("retrievalHitId", row.getRetrievalHitId());
            item.put("issueIds", row.getIssueIds());
            item.put("authorityType", row.getAuthorityType());
            item.put("title", row.getTitle());
            item.put("articleOrCaseNo", row.getArticleOrCaseNo());
            item.put("effectiveStatus", row.getEffectiveStatus());
            item.put("validationStatus", row.getValidationStatus());
            item.put("sourceRefs", row.getSourceRefs());
            return item;
        }).toList());
        payload.put("propositions", projection.getPropositions().stream().map(row -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("propositionId", row.getPropositionId());
            item.put("text", row.getText());
            item.put("status", row.getStatus());
            item.put("evidenceIds", row.getEvidenceIds());
            item.put("adverseFactIds", row.getAdverseFactIds());
            item.put("burdenParty", row.getBurdenParty());
            item.put("proofStrength", row.getCurrentProofStrength());
            item.put("sourceRefs", row.getSourceRefs());
            return item;
        }).toList());
        payload.put("elements", projection.getElements().stream().map(row -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("elementId", row.getElementId());
            item.put("name", row.getName());
            item.put("propositionIds", row.getPropositionIds());
            item.put("supportStatus", row.getSupportStatus());
            item.put("missingFactQuestions", row.getMissingFactQuestions());
            item.put("burdenParty", row.getBurdenParty());
            item.put("proofStrength", row.getCurrentProofStrength());
            item.put("sourceRefs", row.getSourceRefs());
            return item;
        }).toList());
        payload.put("evidence", projection.getEvidence());
        payload.put("evidenceMatrix", projection.getEvidenceMatrix().stream().map(row -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> item = objectMapper.convertValue(row, LinkedHashMap.class);
            // Gold topology fields remain canonical/persisted but are not duplicated in the bounded
            // P06-P10 prompt: elements are already serialized above and priority is derivable.
            item.remove("elementIds");
            item.remove("priority");
            return item;
        }).toList());
        payload.put("rules", Map.of(
                "deterministicProjectionAuthoritative", true,
                "narrativePolishOnly", true,
                "noNewFactsAuthoritiesRatiosCausationDamages", true,
                "conclusionTypeImmutable", true));
        return finish(doc, nodeCode, payload,
                projection.getPropositions().size(), projection.getIssues().size());
    }

    /**
     * P06--P10 不能共用“大而全”上下文。账本、检索和事实均按节点职责裁剪，
     * 付款计划始终保留结构化四期索引，而非合同原文。
     */
    private static void tailorResultPayload(String nodeCode, Map<String, Object> payload) {
        switch (nodeCode) {
            case "P06" -> {
                reduceList(payload, "keyFacts", 8, 150);
                reduceList(payload, "disputes", 3, 140);
                reduceRetrieval(payload, 3, 160);
                payload.remove("attachmentLedger");
                payload.remove("evidenceIndex");
            }
            case "P07" -> {
                reduceList(payload, "keyFacts", 6, 130);
                reduceList(payload, "disputes", 3, 140);
                reduceRetrieval(payload, 3, 160);
                payload.remove("attachmentLedger");
                // P07 的输出契约要求 sourceIds；删除 evidenceIndex 会造成模型既被要求
                // 引用又看不到允许引用的附件/事实，P11 只能事后剔除。
                reduceList(payload, "evidenceIndex", 8, 90);
            }
            case "P08" -> {
                reduceList(payload, "keyFacts", 4, 100);
                reduceList(payload, "disputes", 3, 100);
                reduceRetrieval(payload, 1, 80);
                payload.remove("attachmentLedger");
                payload.remove("claims");
                payload.remove("evidenceIndex");
                payload.remove("claimLedgerSummary");
                payload.remove("claimLedgerRule");
                // 多期场景由 OpinionResultHandler 强制分片注入该期全文；编译态只留骨架。
            }
            case "P09" -> {
                payload.remove("keyFacts");
                payload.remove("disputes");
                payload.remove("retrieval");
                payload.remove("evidenceIndex");
                payload.remove("factCompleteness");
                payload.remove("claims");
                payload.remove("paymentPlan");
                payload.remove("claimLedgerSummary");
                payload.remove("parties");
                reduceList(payload, "attachmentLedger", 8, 80);
            }
            case "P10" -> {
                reduceList(payload, "keyFacts", 4, 100);
                reduceList(payload, "disputes", 3, 100);
                payload.remove("attachmentLedger");
                payload.remove("retrieval");
                payload.remove("evidenceIndex");
                payload.remove("claims");
            }
            default -> { }
        }
    }

    private List<Map<String, Object>> compactLedger(CaseAnalysisSessionDocument doc) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AttachmentConsumptionLedger.Entry entry : ledgerResolver.resolve(doc == null ? null : doc.getSync()).entries()) {
            if (entry == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("attachmentId", safe(entry.attachmentId()));
            row.put("fileName", safe(entry.fileName()));
            row.put("classification", safe(entry.classification()));
            row.put("evidenceRole", clip(entry.evidenceRole(), AUDIT_TITLE_LIMIT));
            row.put("factIds", entry.factIds() == null ? List.of() : entry.factIds().stream().limit(6).toList());
            if (StringUtils.hasText(entry.verificationGaps())) row.put("verificationGaps", clip(entry.verificationGaps(), AUDIT_TITLE_LIMIT));
            out.add(row);
        }
        return out;
    }

    /** P11 只审计各成果的有界摘要、引用索引与完整性；完整成果仍由规则门禁逐项校验。 */
    public CompiledNodeContext compileP11(CaseAnalysisContext ctx, CaseAnalysisResults results) {
        CaseAnalysisSessionDocument doc = ctx == null ? null : ctx.getDoc();
        CaseOrganizeSnapshot organize = doc == null ? null : doc.getOrganize();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contextVersion", "P11-AUDIT-CONTEXT-V1");
        payload.put("resultAudit", compactResultAudit(results));
        payload.put("paymentPlan", paymentPlanForContext(organize, 72));
        payload.put(
                "paymentPlanRule",
                "paymentPlan 为 P03 已落库的逐期结构。若存在 CONFIRMED/结构化期次，不得以「P03-P10 未保留付款计划」为由 BLOCK；"
                        + "只能指出各期 conditionStatus/claimStatus/证据缺口，不能否定计划本身已识别。");
        payload.put("retrieval", compactRetrieval(ctx, false));
        payload.put("factCompleteness", completeness(doc));
        payload.put("rules", Map.of(
                "emptyResultRule", "模型未形成替代成果时不得拒绝既有成果。",
                "citationRule", "仅依据输入中的证据索引提出核验意见，不得编造引用。"));
        return finish(doc, "P11", payload, 0, doc == null || doc.getDisputes() == null ? 0 : doc.getDisputes().size());
    }

    /** P05 已由 StageProjector 做了单争点切片；此处统一做调用前预算门禁并生成 Manifest。 */
    @SuppressWarnings("unchecked")
    public CompiledNodeContext compileP05(CaseAnalysisSessionDocument doc, String projectedJson) {
        try {
            Map<String, Object> payload = objectMapper.readValue(projectedJson, LinkedHashMap.class);
            return finish(doc, "P05", payload, 0, size(payload.get("disputes"), null));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("P05 上下文投影不是合法 JSON：" + e.getMessage(), e);
        }
    }

    private CompiledNodeContext finish(CaseAnalysisSessionDocument doc, String nodeCode,
            Map<String, Object> payload, int candidateFacts, int candidateDisputes) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            List<String> budgetActions = new ArrayList<>();
            if (json.length() > BUSINESS_BUDGET) {
                shrinkForBudget(payload, false, budgetActions);
                json = objectMapper.writeValueAsString(payload);
            }
            if (json.length() > BUSINESS_BUDGET) {
                shrinkForBudget(payload, true, budgetActions);
                json = objectMapper.writeValueAsString(payload);
            }
            if (json.length() > BUSINESS_BUDGET) {
                // 第三轮：保留付款期骨架（phase/status/证据 id），去掉重账本；条件长文留给分片/取证。
                shrinkPaymentPlanSkeleton(payload, budgetActions);
                payload.remove("claimLedger");
                payload.remove("factLedger");
                payload.remove("partyResolutions");
                Object claimSummary = payload.get("claimLedgerSummary");
                if (claimSummary instanceof Map<?, ?> map) {
                    payload.put("claimLedgerSummary", compactValue(map, 2, 60));
                }
                budgetActions.add("DROP_HEAVY_LEDGERS_KEEP_PAYMENT_SKELETON");
                json = objectMapper.writeValueAsString(payload);
            }
            if (json.length() > BUSINESS_BUDGET) {
                throw new IllegalStateException("CONTEXT_BUDGET_EXCEEDED: node=" + nodeCode
                        + " chars=" + json.length() + " budget=" + BUSINESS_BUDGET
                        + " actions=" + budgetActions + "；请检查节点字段白名单与事实裁剪。");
            }
            Map<String, Object> manifest = new LinkedHashMap<>();
            manifest.put("node", nodeCode);
            manifest.put("modelInputLimit", MODEL_LIMIT);
            manifest.put("businessBudget", BUSINESS_BUDGET);
            manifest.put("inputChars", json.length());
            manifest.put("candidateFacts", candidateFacts);
            manifest.put("includedFacts", size(payload.get("keyFacts"), payload.get("factBullets")));
            manifest.put("candidateDisputes", candidateDisputes);
            manifest.put("includedDisputes", size(payload.get("disputes"), null));
            manifest.put("paymentPhaseCount", paymentPhaseCount(payload.get("paymentPlan")));
            manifest.put("budgetActions", budgetActions);
            manifest.put("sessionId", doc == null ? null : doc.getSessionId());
            CaseAnalysisInvocationLog.stageWithSession(doc == null ? null : doc.getSessionId(),
                    nodeCode, "上下文编译完成", "manifest=" + manifest);
            return new CompiledNodeContext(json, manifest);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("节点上下文编译失败：" + nodeCode + " " + e.getMessage(), e);
        }
    }

    /**
     * 结构化收缩：首先删除低价值检索，再压缩普通事实/争点；paymentPlan 从不在这里裁剪。
     * 不对 JSON 串做 substring，确保仍满足节点输入结构。
     */
    @SuppressWarnings("unchecked")
    private static void shrinkForBudget(Map<String, Object> payload, boolean aggressive, List<String> actions) {
        int factKeep = aggressive ? 8 : 12;
        int textLimit = aggressive ? 120 : 180;
        reduceRetrieval(payload, aggressive ? 1 : 2, aggressive ? 80 : 120);
        actions.add(aggressive ? "DROP_RETRIEVAL_TO_1" : "DROP_LOW_SCORE_RETRIEVAL");
        reduceList(payload, "factBullets", factKeep, textLimit);
        reduceList(payload, "keyFacts", factKeep, textLimit);
        reduceList(payload, "claimBullets", aggressive ? 4 : 6, textLimit);
        reduceList(payload, "claims", aggressive ? 4 : 6, textLimit);
        reduceList(payload, "conflicts", aggressive ? 3 : 5, textLimit);
        reduceList(payload, "disputes", aggressive ? 3 : 5, textLimit);
        reduceList(payload, "evidenceIndex", aggressive ? 4 : 8, 80);
        reduceList(payload, "claimLedger", aggressive ? 2 : 4, aggressive ? 80 : 120);
        reduceList(payload, "factLedger", aggressive ? 4 : 8, aggressive ? 80 : 120);
        reduceList(payload, "partyResolutions", aggressive ? 2 : 4, aggressive ? 80 : 120);
        Object claimSummary = payload.get("claimLedgerSummary");
        if (claimSummary instanceof Map<?, ?> map) {
            payload.put("claimLedgerSummary", compactValue(map, aggressive ? 2 : 4, aggressive ? 60 : 100));
        }
        Object audit = payload.get("resultAudit");
        if (audit instanceof Map<?, ?> map) {
            payload.put("resultAudit", compactValue(map, aggressive ? 2 : 4, aggressive ? 60 : 100));
            actions.add(aggressive ? "COMPACT_AUDIT_TO_LOCATORS" : "COMPACT_RESULT_AUDIT");
        }
        actions.add(aggressive ? "COMPACT_FACT_TEXT_120" : "COMPACT_FACT_TEXT_180");
    }

    /**
     * 付款计划不得删除期次行；第三轮收缩只保留骨架字段（含条件码/缺口），剥离条款原文。
     */
    @SuppressWarnings("unchecked")
    private static void shrinkPaymentPlanSkeleton(Map<String, Object> payload, List<String> actions) {
        Object value = payload.get("paymentPlan");
        if (!(value instanceof List<?> rows) || rows.isEmpty()) {
            return;
        }
        List<Object> out = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> slim = new LinkedHashMap<>();
            for (String key : List.of(
                    "phase", "ratio", "amount", "status", "conditionStatus", "claimStatus",
                    "dispute", "source", "evidenceFactIds", "evidencePages", "phaseCount",
                    "conditionCodes", "missingEvidence")) {
                if (raw.containsKey(key)) {
                    slim.put(key, raw.get(key));
                }
            }
            out.add(slim);
        }
        payload.put("paymentPlan", out);
        actions.add("COMPACT_PAYMENT_PLAN_SKELETON_CODES");
    }

    private static void reduceList(Map<String, Object> payload, String key, int max, int textLimit) {
        Object value = payload.get(key);
        if (!(value instanceof List<?> source)) return;
        List<Object> out = new ArrayList<>();
        for (Object item : source) {
            if (item == null || out.size() >= max) continue;
            out.add(compactValue(item, max, textLimit));
        }
        payload.put(key, out);
    }

    /** 保留法条、案例两类证据各至少一条，不能因原列表排序让其中一类消失。 */
    private static void reduceRetrieval(Map<String, Object> payload, int perKind, int textLimit) {
        Object value = payload.get("retrieval");
        if (!(value instanceof List<?> source)) return;
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Object> out = new ArrayList<>();
        for (Object item : source) {
            if (!(item instanceof Map<?, ?> raw)) continue;
            String kind = safeValue(raw.get("kind"));
            int used = counts.getOrDefault(kind, 0);
            if (used >= perKind) continue;
            counts.put(kind, used + 1);
            out.add(compactValue(item, perKind, textLimit));
        }
        payload.put("retrieval", out);
    }

    @SuppressWarnings("unchecked")
    private static Object compactValue(Object value, int listMax, int textLimit) {
        if (value instanceof String text) return clip(text, textLimit);
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            for (Object item : list) {
                if (item == null || out.size() >= listMax) continue;
                out.add(compactValue(item, listMax, textLimit));
            }
            return out;
        }
        if (value instanceof Map<?, ?> raw) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object v = entry.getValue();
                // 付款计划在外层被完整保留；争点/检索内的长字段可压缩。
                out.put(key, compactValue(v, listMax, textLimit));
            }
            return out;
        }
        return value;
    }

    private static int size(Object first, Object fallback) {
        Object target = first instanceof List<?> ? first : fallback;
        return target instanceof List<?> values ? values.size() : 0;
    }

    /** paymentPlan 可能是逐期明细，也可能是超大计划的索引组；观测指标必须始终报告真实期次数。 */
    private static int paymentPhaseCount(Object value) {
        if (!(value instanceof List<?> rows)) return 0;
        int total = 0;
        for (Object row : rows) {
            if (row instanceof Map<?, ?> map && map.get("phaseCount") instanceof Number count) {
                total += count.intValue();
            } else {
                total++;
            }
        }
        return total;
    }

    private static Map<String, List<String>> parties(CaseOrganizeSnapshot organize) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        out.put("plaintiffs", organize == null || organize.getPlaintiffs() == null ? List.of() : organize.getPlaintiffs());
        out.put("defendants", organize == null || organize.getDefendants() == null ? List.of() : organize.getDefendants());
        out.put("thirdParties", organize == null || organize.getThirdParties() == null ? List.of() : organize.getThirdParties());
        return out;
    }

    private static List<String> compactFacts(CaseOrganizeSnapshot organize, int textLimit) {
        return capLines(organize == null ? List.of() : organize.getFacts(), MAX_FACTS, textLimit);
    }

    private static List<Map<String, Object>> paymentPlanForContext(CaseOrganizeSnapshot organize) {
        return paymentPlanForContext(organize, TEXT_LIMIT);
    }

    /**
     * 付款计划入模策略：
     * <ul>
     *   <li>{@code textLimit <= 100}：骨架模式——期次/金额/状态/条件码/缺口码，不含条款原文（原文留服务端账本）</li>
     *   <li>{@code textLimit > 100}：允许截断条款提示（仅单期分片等确需读条件的场景）</li>
     * </ul>
     */
    private static List<Map<String, Object>> paymentPlanForContext(CaseOrganizeSnapshot organize, int textLimit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (organize == null || organize.getPaymentPhases() == null) return out;
        boolean skeleton = textLimit <= 100;
        List<ContractPaymentPhase> phases = organize.getPaymentPhases().stream()
                .filter(java.util.Objects::nonNull).toList();
        for (ContractPaymentPhase phase : phases) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("phase", safe(phase.getPhase()));
            row.put("ratio", safe(phase.getRatio()));
            row.put("amount", safe(phase.getAmount()));
            row.put("status", safe(phase.getStatus()));
            row.put("conditionStatus", safe(phase.getConditionStatus()));
            row.put("claimStatus", safe(phase.getClaimStatus()));
            row.put("dispute", safe(phase.getDispute()));
            row.put("source", safe(phase.getSource()));
            row.put("evidenceFactIds", phase.getEvidenceFactIds() == null ? List.of() : phase.getEvidenceFactIds());
            if (phase.getMissingEvidenceTypes() != null && !phase.getMissingEvidenceTypes().isEmpty()) {
                row.put("missingEvidence", phase.getMissingEvidenceTypes());
            }
            List<String> codes = conditionCodes(phase);
            if (!codes.isEmpty()) {
                row.put("conditionCodes", codes);
            }
            if (!skeleton) {
                row.put("conditions", clip(phase.getConditions(), textLimit));
                row.put("dueRule", clip(phase.getDueRule(), Math.min(textLimit, 120)));
            }
            out.add(row);
        }
        return out;
    }

    private static List<String> conditionCodes(ContractPaymentPhase phase) {
        List<String> codes = new ArrayList<>();
        if (phase.getConditionItems() == null) {
            return codes;
        }
        for (var item : phase.getConditionItems()) {
            if (item == null || !StringUtils.hasText(item.getCode())) {
                continue;
            }
            String status = StringUtils.hasText(item.getProofStatus()) ? item.getProofStatus() : "UNPROVEN";
            codes.add(item.getCode() + ":" + status);
        }
        return codes;
    }

    private static List<Map<String, Object>> compactDisputes(List<CaseDisputeItem> disputes, int textLimit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (disputes == null) return out;
        for (CaseDisputeItem item : disputes) {
            if (item == null || out.size() >= MAX_DISPUTES) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", safe(item.getId()));
            row.put("title", clip(item.getTitle(), AUDIT_TITLE_LIMIT));
            row.put("factBasis", clip(item.getFactBasis(), textLimit));
            out.add(row);
        }
        return out;
    }

    /** DualPath 仍保留完整命中供引用净化；编译给 LLM 时只下发定位 + 短摘要。 */
    private static List<Map<String, Object>> compactRetrieval(CaseAnalysisContext ctx, boolean includeExcerpt) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (ctx == null) return out;
        appendRetrieval(out, "STATUTE", ctx.getStatuteHits(), RESULT_STATUTE_KEEP, includeExcerpt);
        appendRetrieval(out, "CASE", ctx.getCaseHits(), RESULT_CASE_KEEP, includeExcerpt);
        return out;
    }

    /** 只下发真实调用的来源 ID 与定位，作为模型成果可选引用白名单。 */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> evidenceIndex(CaseAnalysisSessionDocument doc) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (doc == null) return out;
        // 附件/事实并不是 MCP ToolEvidence，但同样是本轮可引用的证据。
        if (doc.getSync() != null && doc.getSync().getAttachmentFactPacks() != null) {
            for (String pack : doc.getSync().getAttachmentFactPacks()) {
                try {
                    com.fasterxml.jackson.databind.JsonNode root = new ObjectMapper().readTree(pack);
                    String attachmentId = root.path("attachmentId").asText("");
                    String fileName = root.path("fileName").asText("");
                    if (StringUtils.hasText(attachmentId)) {
                        Map<String, Object> attachment = new LinkedHashMap<>();
                        attachment.put("sourceId", attachmentId);
                        attachment.put("toolType", "ATTACHMENT");
                        attachment.put("toolName", fileName);
                        attachment.put("locator", fileName);
                        if (!out.contains(attachment)) out.add(attachment);
                    }
                    for (com.fasterxml.jackson.databind.JsonNode fact : root.path("facts")) {
                        String factId = fact.path("factId").asText("");
                        if (!StringUtils.hasText(factId)) continue;
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("sourceId", factId);
                        row.put("toolType", "FACT");
                        row.put("toolName", fileName);
                        row.put("locator", fileName + ":p." + fact.path("pageFrom").asInt(0));
                        if (!out.contains(row)) out.add(row);
                    }
                } catch (Exception ignored) {
                    // 单个历史事实包损坏不影响其它证据白名单。
                }
            }
        }
        if (doc.getNodeRuns() == null) return out;
        for (var run : doc.getNodeRuns()) {
            if (run == null || run.getMeta() == null || !(run.getMeta().get("toolEvidence") instanceof List<?> trace)) continue;
            for (Object item : trace) {
                if (!(item instanceof Map<?, ?> raw)) continue;
                Object sourceId = raw.get("sourceId");
                if (sourceId == null || String.valueOf(sourceId).isBlank()) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("sourceId", String.valueOf(sourceId));
                row.put("toolType", safeValue(raw.get("toolType")));
                row.put("toolName", safeValue(raw.get("toolName")));
                row.put("locator", safeValue(raw.get("locator")));
                if (!out.contains(row)) out.add(row);
            }
        }
        return out;
    }

    private static String safeValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Map<String, Object> compactResultAudit(CaseAnalysisResults results) {
        Map<String, Object> audit = new LinkedHashMap<>();
        if (results == null) {
            return audit;
        }
        audit.put("judgment", auditJudgment(results.getJudgment()));
        audit.put("lawApply", auditLawApply(results.getLawApply()));
        audit.put("opinion", auditOpinion(results.getOpinion()));
        audit.put("evidence", auditEvidence(results.getEvidence()));
        audit.put("extend", auditExtend(results.getExtend()));
        return audit;
    }

    private static Map<String, Object> auditJudgment(CaseAnalysisResults.JudgmentBlock block) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (block == null) {
            row.put("empty", true);
            row.put("similarCaseCount", 0);
            return row;
        }
        List<Map<String, Object>> locators = locators(block.getSimilarCases(), 6);
        row.put("empty", locators.isEmpty() && !StringUtils.hasText(block.getNote()));
        row.put("note", clip(block.getNote(), RESULT_TEXT_LIMIT));
        row.put("similarCaseCount", size(block.getSimilarCases(), null));
        row.put("similarCases", locators);
        row.put("sourceIds", capIds(block.getSourceIds()));
        return row;
    }

    private static Map<String, Object> auditLawApply(CaseAnalysisResults.LawApplyBlock block) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (block == null) {
            row.put("empty", true);
            row.put("statuteCount", 0);
            row.put("caseCount", 0);
            return row;
        }
        List<Map<String, Object>> statutes = locators(block.getStatutes(), 6);
        List<Map<String, Object>> cases = locators(block.getCases(), 6);
        row.put("empty", statutes.isEmpty() && cases.isEmpty());
        row.put("statuteCount", size(block.getStatutes(), null));
        row.put("statutes", statutes);
        row.put("caseCount", size(block.getCases(), null));
        row.put("cases", cases);
        row.put("emptyHint", clip(block.getEmptyHint(), AUDIT_TITLE_LIMIT));
        row.put("sourceIds", capIds(block.getSourceIds()));
        return row;
    }

    private static Map<String, Object> auditOpinion(CaseAnalysisResults.OpinionBlock block) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (block == null) {
            row.put("empty", true);
            row.put("sectionCount", 0);
            return row;
        }
        List<String> headings = headings(block.getSections(), 6);
        row.put("empty", !StringUtils.hasText(block.getTitle()) && headings.isEmpty());
        row.put("title", clip(block.getTitle(), AUDIT_TITLE_LIMIT));
        row.put("sectionCount", size(block.getSections(), null));
        row.put("sectionHeadings", headings);
        row.put("sourceIds", capIds(block.getSourceIds()));
        return row;
    }

    private static Map<String, Object> auditEvidence(CaseAnalysisResults.EvidenceBlock block) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (block == null) {
            row.put("empty", true);
            row.put("existingCount", 0);
            row.put("toCollectCount", 0);
            return row;
        }
        row.put("empty", size(block.getExisting(), null) == 0 && size(block.getToCollect(), null) == 0);
        row.put("existingCount", size(block.getExisting(), null));
        row.put("existing", locators(block.getExisting(), 6));
        row.put("toCollectCount", size(block.getToCollect(), null));
        row.put("toCollect", locators(block.getToCollect(), 6));
        row.put("sourceIds", capIds(block.getSourceIds()));
        return row;
    }

    private static Map<String, Object> auditExtend(CaseAnalysisResults.ExtendBlock block) {
        Map<String, Object> row = new LinkedHashMap<>();
        if (block == null) {
            row.put("empty", true);
            row.put("itemCount", 0);
            return row;
        }
        row.put("empty", size(block.getItems(), null) == 0 && size(block.getQuestions(), null) == 0);
        row.put("itemCount", size(block.getItems(), null));
        row.put("items", locators(block.getItems(), 6));
        row.put("questions", capLines(block.getQuestions(), 6, AUDIT_TITLE_LIMIT));
        row.put("sourceIds", capIds(block.getSourceIds()));
        return row;
    }

    private static List<Map<String, Object>> locators(List<Map<String, Object>> items, int max) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (items == null) return out;
        for (Map<String, Object> item : items) {
            if (item == null || out.size() >= max) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            putIfPresent(row, "name", item.get("name"));
            putIfPresent(row, "articleNo", item.get("articleNo"));
            putIfPresent(row, "title", item.get("title"));
            putIfPresent(row, "caseNo", item.get("caseNo"));
            putIfPresent(row, "heading", firstPresent(item, "heading", "question"));
            if (!row.isEmpty()) out.add(row);
        }
        return out;
    }

    private static List<String> headings(List<Map<String, Object>> sections, int max) {
        List<String> out = new ArrayList<>();
        if (sections == null) return out;
        for (Map<String, Object> section : sections) {
            if (section == null || out.size() >= max) continue;
            String heading = firstPresent(section, "heading", "title");
            if (StringUtils.hasText(heading)) out.add(clip(heading, AUDIT_TITLE_LIMIT));
        }
        return out;
    }

    private static List<String> capIds(List<String> ids) {
        return capLines(ids, 8, AUDIT_TITLE_LIMIT);
    }

    private static void putIfPresent(Map<String, Object> row, String key, Object value) {
        if (value == null) return;
        String text = clip(String.valueOf(value), AUDIT_TITLE_LIMIT);
        if (StringUtils.hasText(text)) row.put(key, text);
    }

    private static String firstPresent(Map<String, Object> item, String... keys) {
        if (item == null) return "";
        for (String key : keys) {
            Object value = item.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) {
                return clip(String.valueOf(value), AUDIT_TITLE_LIMIT);
            }
        }
        return "";
    }

    private static void appendRetrieval(
            List<Map<String, Object>> out, String kind, List<?> hits, int keep, boolean includeExcerpt) {
        if (hits == null) return;
        int added = 0;
        for (Object hit : hits) {
            if (hit == null || added >= keep) continue;
            out.add(slimRetrievalHit(kind, hit, includeExcerpt));
            added++;
        }
    }

    private static Map<String, Object> slimRetrievalHit(String kind, Object hit, boolean includeExcerpt) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        if (hit instanceof DocumentPanelItem item) {
            if ("STATUTE".equals(kind)) {
                row.put("name", safe(item.getName()));
                row.put("articleNo", safe(item.getArticleNo()));
                if (includeExcerpt) {
                    row.put("content", clip(firstText(item.getContent(), item.getExplanation()), RESULT_RETRIEVAL_TEXT));
                }
            } else {
                row.put("caseNo", safe(item.getCaseNo()));
                row.put("title", clip(item.getTitle(), AUDIT_TITLE_LIMIT));
                if (includeExcerpt) {
                    row.put("summary", clip(firstText(item.getSummary(), item.getCourtOpinion()), RESULT_RETRIEVAL_TEXT));
                }
            }
            return row;
        }
        if (hit instanceof Map<?, ?> map) {
            row.put("name", clip(safeValue(map.get("name")), AUDIT_TITLE_LIMIT));
            row.put("articleNo", clip(safeValue(map.get("articleNo")), AUDIT_TITLE_LIMIT));
            row.put("caseNo", clip(safeValue(map.get("caseNo")), AUDIT_TITLE_LIMIT));
            row.put("title", clip(safeValue(map.get("title")), AUDIT_TITLE_LIMIT));
            if (includeExcerpt) {
                String excerpt = firstText(safeValue(map.get("content")), safeValue(map.get("summary")));
                row.put("summary", clip(excerpt, RESULT_RETRIEVAL_TEXT));
            }
            return row;
        }
        if (includeExcerpt) {
            row.put("summary", clip(String.valueOf(hit), RESULT_RETRIEVAL_TEXT));
        }
        return row;
    }

    private static String firstText(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (StringUtils.hasText(value)) return value;
        }
        return "";
    }

    private static Object completeness(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getKnowledgeGraph() == null || doc.getKnowledgeGraph().getCompleteness() == null) {
            return Map.of("status", "UNKNOWN");
        }
        var report = doc.getKnowledgeGraph().getCompleteness();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", report.getProfileCode());
        out.put("status", report.getOverallStatus());
        List<String> missing = new ArrayList<>();
        if (report.getItems() != null) {
            report.getItems().forEach(item -> {
                if (item != null && !"COMPLETE".equalsIgnoreCase(item.getStatus())) missing.add(item.getKey());
            });
        }
        out.put("nonCompleteKeys", missing);
        return out;
    }

    private static List<String> capLines(List<String> source, int max) {
        return capLines(source, max, TEXT_LIMIT);
    }

    private static List<String> capLines(List<String> source, int max, int textLimit) {
        List<String> out = new ArrayList<>();
        if (source == null) return out;
        for (String value : source) {
            if (!StringUtils.hasText(value) || out.size() >= max) continue;
            out.add(clip(value, textLimit));
        }
        return out;
    }

    private static String clip(String value, int max) {
        if (!StringUtils.hasText(value)) return "";
        String normalized = value.trim();
        return normalized.length() <= max ? normalized : normalized.substring(0, max) + "…";
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
