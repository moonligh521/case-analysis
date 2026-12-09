package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisNodeContracts;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.EvidenceStatus;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.PaymentConditionProfile;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 根治路径 P05：独立节点 {@link #NODE_CODE} 一次/分批阐释。
 * <p>模板仅作本地修复基准，不得在模型失败时冒充深度分析成功。
 */
@Component
@RequiredArgsConstructor
public class P05BatchElaborator {

    public static final String NODE_CODE = "P05_BATCH_CONTRACT_DISPUTES";

    private final CaseAnalysisLlmRunner llmRunner;
    private final CaseAnalysisLlmJsonGate jsonGate;
    private final ObjectMapper objectMapper;
    private final P05OutputValidator outputValidator;
    private final P05AnalysisPacketBuilder packetBuilder;
    private final P05ModelPolicy modelPolicy;

    public List<CaseDisputeItem> elaborate(
            ContractIssueProfile profile,
            LegalResearchSnapshot snapshot,
            List<CaseDisputeItem> candidates,
            String causeCode,
            String causeName,
            List<String> overlays,
            String sessionId) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        long t0 = System.currentTimeMillis();
        List<CaseDisputeItem> templated = templateElaborate(profile, snapshot, candidates);
        try {
            List<CaseDisputeItem> merged = new ArrayList<>();
            List<List<P05IssuePacket>> batches = modelPolicy != null && modelPolicy.isPacketBuilderEnabled()
                    ? packetBuilder.buildBatches(profile, snapshot, candidates, modelPolicy)
                    : List.of();
            if (batches.isEmpty()) {
                String payload = buildLegacyPayload(profile, snapshot, candidates);
                List<CaseDisputeItem> part = callOnce(
                        payload, candidates, causeCode, causeName, overlays);
                if (part.isEmpty()) {
                    throw new IllegalStateException("P05 批量阐释解析为空");
                }
                merged.addAll(part);
            } else {
                Map<String, CaseDisputeItem> byId = indexById(candidates);
                for (List<P05IssuePacket> batch : batches) {
                    var deadline = com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.current();
                    // 不足 45s 时不再开新长调用，直接模板收口（显式标注，避免硬 500）
                    if (deadline != null && deadline.remainingGenerationMs() < 45_000L) {
                        CaseAnalysisInvocationLog.stageWithSession(
                                sessionId, NODE_CODE, "批次预算不足改模板收口",
                                "remainingGenerationMs=" + deadline.remainingGenerationMs()
                                        + " merged=" + merged.size());
                        fillMissingFromTemplates(merged, templated);
                        break;
                    }
                    List<CaseDisputeItem> batchCandidates = candidatesForBatch(batch, byId);
                    if (batchCandidates.isEmpty()) {
                        continue;
                    }
                    String payload = objectMapper.writeValueAsString(Map.of(
                            "node", NODE_CODE,
                            "disputes", batch.stream().map(P05IssuePacket::toMap).toList()));
                    List<CaseDisputeItem> part;
                    try {
                        part = callOnce(payload, batchCandidates, causeCode, causeName, overlays);
                    } catch (com.moonligh.caseanalysis.common.model.ModelCallTimeoutException timeout) {
                        CaseAnalysisInvocationLog.stageWithSession(
                                sessionId, NODE_CODE, "批次超时改模板收口",
                                "timeoutMs=" + timeout.timeoutMs() + " merged=" + merged.size());
                        fillMissingFromTemplates(merged, templated);
                        break;
                    }
                    if (part.isEmpty() || part.size() != batchCandidates.size()) {
                        CaseAnalysisInvocationLog.stageWithSession(
                                sessionId, NODE_CODE, "批次不完整改模板收口",
                                "expected=" + batchCandidates.size() + " got=" + part.size());
                        fillMissingFromTemplates(merged, templated);
                        break;
                    }
                    for (CaseDisputeItem item : part) {
                        if (item != null && merged.stream().noneMatch(x -> item.getId().equals(x.getId()))) {
                            merged.add(item);
                        }
                    }
                }
                if (merged.size() != candidates.size()) {
                    fillMissingFromTemplates(merged, templated);
                }
                if (merged.size() != candidates.size()) {
                    throw new IllegalStateException(
                            "P05 分批合并不完整：expected=" + candidates.size()
                                    + " got=" + merged.size());
                }
            }
            List<CaseDisputeItem> repaired =
                    outputValidator.validateAndRepair(merged, templated, snapshot);
            CaseAnalysisInvocationLog.stageWithSession(
                    sessionId, NODE_CODE, "OK",
                    "p05ModelMs=" + (System.currentTimeMillis() - t0)
                            + " disputes=" + repaired.size()
                            + " batches=" + Math.max(1, batches.size()));
            return repaired;
        } catch (RuntimeException e) {
            CaseAnalysisInvocationLog.stageWithSession(
                    sessionId, NODE_CODE, "FAILED",
                    "reason=" + e.getMessage() + " p05ModelMs=" + (System.currentTimeMillis() - t0));
            throw e;
        } catch (Exception e) {
            CaseAnalysisInvocationLog.stageWithSession(
                    sessionId, NODE_CODE, "FAILED",
                    "reason=" + e.getMessage() + " p05ModelMs=" + (System.currentTimeMillis() - t0));
            throw new IllegalStateException("P05 批量阐释失败：" + e.getMessage(), e);
        }
    }

    private List<CaseDisputeItem> callOnce(
            String payload,
            List<CaseDisputeItem> expectedCandidates,
            String causeCode,
            String causeName,
            List<String> overlays) throws Exception {
        String raw = null;
        try {
            raw = llmRunner.call(
                    NODE_CODE, causeCode, causeName, payload,
                    overlays == null ? List.of() : overlays);
            String json = jsonGate.parseAndValidate(
                    NODE_CODE, raw, CaseAnalysisNodeContracts.outputSchema(NODE_CODE));
            List<CaseDisputeItem> parsed = parseBatch(json, expectedCandidates);
            return parsed.isEmpty() ? List.of() : parsed;
        } catch (com.moonligh.caseanalysis.common.model.ModelCallTimeoutException timeout) {
            throw timeout;
        } catch (Exception first) {
            // 格式修复：只送模型原始输出 + schema，禁止用异常消息冒充 raw
            if (!StringUtils.hasText(raw)) {
                throw new IllegalStateException("P05 模型调用失败：" + first.getMessage(), first);
            }
            try {
                String repairPayload = objectMapper.writeValueAsString(Map.of(
                        "schema", CaseAnalysisNodeContracts.outputSchema(NODE_CODE),
                        "raw", raw));
                String raw2 = llmRunner.call(
                        NODE_CODE, causeCode, causeName, repairPayload,
                        overlays == null ? List.of() : overlays);
                String json2 = jsonGate.parseAndValidate(
                        NODE_CODE, raw2, CaseAnalysisNodeContracts.outputSchema(NODE_CODE));
                List<CaseDisputeItem> parsed = parseBatch(json2, expectedCandidates);
                return parsed.isEmpty() ? List.of() : parsed;
            } catch (com.moonligh.caseanalysis.common.model.ModelCallTimeoutException timeout) {
                throw timeout;
            } catch (Exception ignored) {
                return List.of();
            }
        }
    }

    private static void fillMissingFromTemplates(
            List<CaseDisputeItem> merged, List<CaseDisputeItem> templated) {
        if (templated == null) {
            return;
        }
        for (CaseDisputeItem t : templated) {
            if (t != null && merged.stream().noneMatch(x -> t.getId().equals(x.getId()))) {
                merged.add(t);
            }
        }
    }

    private static Map<String, CaseDisputeItem> indexById(List<CaseDisputeItem> candidates) {
        Map<String, CaseDisputeItem> byId = new LinkedHashMap<>();
        for (CaseDisputeItem c : candidates) {
            if (c != null && StringUtils.hasText(c.getId())) {
                byId.put(c.getId(), c);
            }
        }
        return byId;
    }

    private static List<CaseDisputeItem> candidatesForBatch(
            List<P05IssuePacket> batch, Map<String, CaseDisputeItem> byId) {
        List<CaseDisputeItem> out = new ArrayList<>();
        if (batch == null || byId == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (P05IssuePacket p : batch) {
            if (p == null || !StringUtils.hasText(p.issueId()) || !seen.add(p.issueId())) {
                continue;
            }
            CaseDisputeItem c = byId.get(p.issueId());
            if (c != null) {
                out.add(c);
            }
        }
        return out;
    }

    private String buildLegacyPayload(
            ContractIssueProfile profile, LegalResearchSnapshot snapshot, List<CaseDisputeItem> candidates)
            throws Exception {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("node", NODE_CODE);
        List<Map<String, Object>> disputes = new ArrayList<>();
        for (CaseDisputeItem d : candidates) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("issueId", d.getId());
            row.put("title", d.getTitle());
            row.put("factBasis", d.getFactBasis());
            disputes.add(row);
        }
        root.put("disputes", disputes);
        if (snapshot != null) {
            root.put("resolvedRules", snapshot.resolvedRules());
            List<Map<String, Object>> cites = new ArrayList<>();
            if (snapshot.citations() != null) {
                for (AuthorityCitation c : snapshot.citations()) {
                    if (c == null || c.level() != AuthorityLevel.A_PRIMARY) {
                        continue;
                    }
                    Map<String, Object> cite = new LinkedHashMap<>();
                    cite.put("articleId", c.articleId());
                    cite.put("citationText", c.citationText());
                    cite.put("articleNo", c.articleNo());
                    cites.add(cite);
                }
            }
            root.put("authorityCitations", cites);
        }
        if (profile != null) {
            root.put("paymentConditions", profile.paymentConditions());
            root.put("pendingCheckIds", profile.pendingCheckIds());
            root.put("factAnchors", profile.factAnchors());
        }
        return objectMapper.writeValueAsString(root);
    }

    private List<CaseDisputeItem> parseBatch(String raw, List<CaseDisputeItem> expectedCandidates)
            throws Exception {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        JsonNode root = objectMapper.readTree(raw);
        JsonNode arr = root.has("disputes") ? root.get("disputes") : root;
        if (arr == null || !arr.isArray()) {
            return List.of();
        }
        Map<String, CaseDisputeItem> byId = new LinkedHashMap<>();
        for (CaseDisputeItem c : expectedCandidates) {
            if (c != null && StringUtils.hasText(c.getId())) {
                byId.put(c.getId(), copyLite(c));
            }
        }
        List<CaseDisputeItem> out = new ArrayList<>();
        for (JsonNode n : arr) {
            if (n == null) {
                continue;
            }
            String id = text(n, "issueId");
            if (!StringUtils.hasText(id)) {
                id = text(n, "id");
            }
            CaseDisputeItem item = StringUtils.hasText(id) ? byId.get(id) : null;
            if (item == null) {
                continue;
            }
            String elaboration = text(n, "elaboration");
            if (!StringUtils.hasText(elaboration)) {
                elaboration = composeElaboration(n);
            }
            item.setElaboration(elaboration);
            item.setAuthorityRefs(readStringList(n.get("authorityRefs")));
            out.add(item);
        }
        return out.size() == expectedCandidates.size() ? out : List.of();
    }

    private static List<String> readStringList(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return out;
        }
        for (JsonNode n : node) {
            if (n != null && StringUtils.hasText(n.asText())) {
                out.add(n.asText().trim());
            }
        }
        return out;
    }

    private static String composeElaboration(JsonNode n) {
        StringBuilder sb = new StringBuilder();
        append(sb, "【主张】", text(n, "claimantView"));
        append(sb, "【抗辩】", text(n, "respondentView"));
        append(sb, "【审慎初步意见】", text(n, "cautiousPreliminaryView"));
        JsonNode unproven = n.get("unprovenElements");
        if (unproven != null && unproven.isArray() && !unproven.isEmpty()) {
            sb.append("【未证明要件】");
            for (JsonNode u : unproven) {
                sb.append(u.asText()).append("；");
            }
            sb.append('\n');
        }
        JsonNode actions = n.get("evidenceActions");
        if (actions != null && actions.isArray() && !actions.isEmpty()) {
            sb.append("【补证动作】");
            for (JsonNode a : actions) {
                sb.append(a.asText()).append("；");
            }
            sb.append('\n');
        }
        JsonNode refs = n.get("authorityRefs");
        if (refs != null && refs.isArray() && !refs.isEmpty()) {
            sb.append("【法源】");
            for (JsonNode r : refs) {
                sb.append(r.asText()).append("；");
            }
        }
        return sb.toString().trim();
    }

    private static void append(StringBuilder sb, String label, String value) {
        if (StringUtils.hasText(value)) {
            sb.append(label).append(value).append('\n');
        }
    }

    private static String text(JsonNode n, String field) {
        return n.hasNonNull(field) ? n.get(field).asText("") : "";
    }

    static List<CaseDisputeItem> templateElaborate(
            ContractIssueProfile profile, LegalResearchSnapshot snapshot, List<CaseDisputeItem> candidates) {
        List<CaseDisputeItem> out = new ArrayList<>();
        for (CaseDisputeItem c : candidates) {
            CaseDisputeItem d = copyLite(c);
            d.setElaboration(templateText(profile, snapshot, c));
            d.setAuthorityRefs(snapshotPrimaryIds(snapshot));
            out.add(d);
        }
        return out;
    }

    private static List<String> snapshotPrimaryIds(LegalResearchSnapshot snapshot) {
        List<String> ids = new ArrayList<>();
        if (snapshot == null || snapshot.citations() == null) {
            return ids;
        }
        for (AuthorityCitation c : snapshot.citations()) {
            if (c != null && c.level() == AuthorityLevel.A_PRIMARY && StringUtils.hasText(c.articleId())) {
                ids.add(c.articleId());
            }
        }
        return ids;
    }

    private static String templateText(
            ContractIssueProfile profile, LegalResearchSnapshot snapshot, CaseDisputeItem c) {
        StringBuilder sb = new StringBuilder();
        sb.append("【审慎初步意见】就「").append(nullToEmpty(c.getTitle())).append("」：");
        sb.append("须同时审查合同/法源依据、已证明事实、未证明要件与补证动作；");
        sb.append("付款/验收/质保等条件未获证实时，不得认定债务已到期或请求应全额支持。\n");
        if (profile != null && profile.paymentConditions() != null) {
            for (PaymentConditionProfile p : profile.paymentConditions()) {
                if (p.conditionStatus() == EvidenceStatus.UNPROVEN
                        || p.paidStatus() == EvidenceStatus.UNPROVEN) {
                    sb.append("【未证明要件】期次").append(p.phaseId())
                            .append(" 条件=").append(p.conditionStatus())
                            .append(" 已付=").append(p.paidStatus()).append("。\n");
                }
            }
        }
        if (profile != null && profile.pendingCheckIds() != null && !profile.pendingCheckIds().isEmpty()) {
            sb.append("【补证动作】请补充待核项：")
                    .append(String.join("、", profile.pendingCheckIds())).append("。\n");
        }
        if (snapshot != null && snapshot.citations() != null) {
            sb.append("【法源】");
            for (AuthorityCitation cite : snapshot.citations()) {
                if (cite.level() == AuthorityLevel.A_PRIMARY) {
                    sb.append(cite.citationText()).append("；");
                }
            }
            sb.append('\n');
        }
        if (snapshot != null && snapshot.resolvedRules() != null) {
            for (ResolvedIssueRule rule : snapshot.resolvedRules()) {
                if (rule.conclusionGuards() != null && !rule.conclusionGuards().isEmpty()) {
                    sb.append("【结论限制】").append(String.join(",", rule.conclusionGuards())).append("。\n");
                    break;
                }
            }
        }
        if (StringUtils.hasText(c.getFactBasis())) {
            sb.append("【事实基础】").append(c.getFactBasis());
        }
        return sb.toString().trim();
    }

    private static CaseDisputeItem copyLite(CaseDisputeItem src) {
        CaseDisputeItem d = new CaseDisputeItem();
        d.setId(src.getId());
        d.setTitle(src.getTitle());
        d.setDisputeType(src.getDisputeType());
        d.setFactBasis(src.getFactBasis());
        d.setRetrievalQuery(src.getRetrievalQuery());
        d.setElaboration(src.getElaboration());
        d.setDescriptionStatus(src.getDescriptionStatus());
        if (src.getAuthorityRefs() != null) {
            d.setAuthorityRefs(new ArrayList<>(src.getAuthorityRefs()));
        }
        return d;
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}
