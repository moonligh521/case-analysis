package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.context.CaseContextCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.context.CompiledNodeContext;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 从流水线上下文构建 {@link ResultInputSnapshot}，供 assembler / 分片器使用。 */
@Component
public class ResultInputSnapshotFactory {

    private final CaseContextCompiler contextCompiler;
    private final AttachmentLedgerResolver ledgerResolver;
    private final ObjectMapper objectMapper;

    public ResultInputSnapshotFactory(
            CaseContextCompiler contextCompiler,
            AttachmentLedgerResolver ledgerResolver,
            ObjectMapper objectMapper) {
        this.contextCompiler = contextCompiler;
        this.ledgerResolver = ledgerResolver;
        this.objectMapper = objectMapper;
    }

    public ResultInputSnapshot fromContext(ResultTab tab, CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx == null ? null : ctx.getDoc();
        CaseOrganizeSnapshot organize = doc == null ? null : doc.getOrganize();
        CompiledNodeContext compiled = null;
        if (contextCompiler != null && tab != null) {
            try {
                compiled = contextCompiler.compileResult(tab.code(), ctx);
            } catch (IllegalStateException budgetEx) {
                // 编译硬预算失败时仍组装 snapshot，交给 ResultContextAssembler / 分片路径，
                // 避免 P08/P09 在进入模型前整节点失败。
                String msg = budgetEx.getMessage() == null ? "" : budgetEx.getMessage();
                if (!msg.contains("CONTEXT_BUDGET_EXCEEDED")) {
                    throw budgetEx;
                }
            }
        }

        Map<String, String> fields = new LinkedHashMap<>();
        if (compiled != null && StringUtils.hasText(compiled.getPayloadJson())) {
            try {
                Map<String, Object> payload = objectMapper.readValue(
                        compiled.getPayloadJson(), new TypeReference<Map<String, Object>>() {});
                flatten(fields, payload);
            } catch (Exception ignored) {
                fields.put("compiledPayload", compiled.getPayloadJson());
            }
        }
        applyTabFieldPolicy(tab, fields);

        // P06-P10 are closed projections. Do not append organize facts, attachment
        // ledgers, OCR, payment clause text, or legacy dispute prose after compiling.
        if (tab != null) {
            String revision = doc == null || doc.getIssueRevision() == null
                    ? "" : String.valueOf(doc.getIssueRevision());
            return new ResultInputSnapshot(
                    revision,
                    fields,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of());
        }

        List<ContractPaymentPhase> phases =
                organize == null || organize.getPaymentPhases() == null
                        ? List.of()
                        : organize.getPaymentPhases();
        if (!phases.isEmpty() && tab != ResultTab.P09) {
            fields.put("paymentPlan", renderPaymentPlan(phases));
        }
        String partyVerify = partyVerifyStatus(organize);
        if (StringUtils.hasText(partyVerify)) {
            fields.put("partyVerifyStatus", partyVerify);
        }

        List<CaseDisputeItem> disputes = doc == null || doc.getDisputes() == null ? List.of() : doc.getDisputes();
        if (!disputes.isEmpty()) {
            fields.put("disputes", renderDisputes(disputes));
        }

        List<ResultInputSnapshot.AttachmentSlice> attachments = ledgerSlices(doc);
        if (!attachments.isEmpty()) {
            fields.put("attachmentLedger", renderAttachments(attachments));
        }

        List<String> pending = pendingTexts(organize);
        if (!pending.isEmpty()) {
            fields.put("pendingChecks", String.join(" | ", pending));
        }

        List<String> criticalFacts = criticalFacts(organize);
        if (!criticalFacts.isEmpty()) {
            fields.put("criticalFactSources", String.join(" | ", criticalFacts));
            fields.putIfAbsent("keyFacts", String.join(" | ", criticalFacts));
        }

        List<String> anchors = evidenceAnchors(organize);
        if (!anchors.isEmpty()) {
            fields.put("evidenceAnchors", String.join(" | ", anchors));
        }

        List<String> laws = verifiedLaws(ctx);
        if (!laws.isEmpty()) {
            fields.put("verifiedCites", String.join(" | ", laws));
            fields.putIfAbsent("statutes", String.join(" | ", laws));
        }
        List<String> cases = caseSummaries(ctx);
        if (!cases.isEmpty()) {
            fields.put("caseSummaries", String.join(" | ", cases));
        }

        if (ctx != null && ctx.getResultPayload() != null) {
            Object ocr = ctx.getResultPayload().get("ocrBody");
            if (ocr != null) {
                fields.putIfAbsent("ocrBody", String.valueOf(ocr));
            }
        }

        Set<String> factIds = new LinkedHashSet<>(anchors);
        Set<String> sourceIds = new LinkedHashSet<>();
        for (ResultInputSnapshot.AttachmentSlice a : attachments) {
            if (StringUtils.hasText(a.attachmentId())) {
                sourceIds.add(a.attachmentId());
            }
        }

        String revision = doc == null || doc.getSessionId() == null ? "" : doc.getSessionId();
        return new ResultInputSnapshot(
                revision,
                fields,
                List.copyOf(factIds),
                List.copyOf(sourceIds),
                phases,
                disputes,
                criticalFacts,
                anchors,
                laws,
                cases,
                attachments,
                pending);
    }

    private List<ResultInputSnapshot.AttachmentSlice> ledgerSlices(CaseAnalysisSessionDocument doc) {
        List<ResultInputSnapshot.AttachmentSlice> out = new ArrayList<>();
        AttachmentConsumptionLedger ledger =
                ledgerResolver.resolve(doc == null ? null : doc.getSync());
        for (AttachmentConsumptionLedger.Entry entry : ledger.entries()) {
            if (entry == null || !StringUtils.hasText(entry.fileName())) {
                continue;
            }
            out.add(new ResultInputSnapshot.AttachmentSlice(
                    entry.attachmentId(),
                    entry.fileName(),
                    entry.classification(),
                    entry.evidenceRole()
                            + (StringUtils.hasText(entry.verificationGaps())
                                    ? ("/" + entry.verificationGaps())
                                    : "")));
        }
        return out;
    }

    /**
     * flatten 会把编译 JSON 全量摊平；按 Tab 再剥掉对本节点无用、且易拖垮超时的重字段。
     * 服务端 organize / 账本仍保留全文，分片与门禁从 snapshot 对象字段取证。
     */
    private static void applyTabFieldPolicy(ResultTab tab, Map<String, String> fields) {
        if (tab == null || fields == null || fields.isEmpty()) {
            return;
        }
        switch (tab) {
            case P08 -> {
                fields.remove("claimLedgerSummary");
                fields.remove("attachmentLedger");
                fields.remove("claims");
                fields.remove("evidenceIndex");
                fields.remove("ocrBody");
                fields.remove("retrieval");
            }
            case P09 -> {
                fields.keySet().removeIf(k ->
                        !"attachmentLedger".equals(k)
                                && !"pendingChecks".equals(k)
                                && !"partyVerifyStatus".equals(k)
                                && !"evidenceClassificationRule".equals(k)
                                && !"rules".equals(k)
                                && !"contextVersion".equals(k));
            }
            case P06, P07, P10 -> {
                fields.remove("ocrBody");
                fields.remove("claimLedger");
                fields.remove("factLedger");
            }
            default -> { }
        }
    }

    private static List<String> pendingTexts(CaseOrganizeSnapshot organize) {
        if (organize == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (organize.getPendingCheckItems() != null) {
            for (PendingCheck check : organize.getPendingCheckItems()) {
                if (check == null) {
                    continue;
                }
                if (StringUtils.hasText(check.getCheckId())) {
                    out.add(check.getCheckId().trim());
                } else if (StringUtils.hasText(check.getMessage())) {
                    out.add(check.getMessage().trim());
                }
            }
        }
        if (out.isEmpty() && organize.getPendingChecks() != null) {
            for (String check : organize.getPendingChecks()) {
                if (StringUtils.hasText(check)) {
                    out.add(check.trim());
                }
            }
        }
        return out;
    }

    private static String partyVerifyStatus(CaseOrganizeSnapshot organize) {
        if (organize == null) {
            return "";
        }
        return "plaintiffs="
                + String.join(",", nullToEmpty(organize.getPlaintiffs()))
                + ";defendants="
                + String.join(",", nullToEmpty(organize.getDefendants()));
    }

    private static List<String> nullToEmpty(List<String> values) {
        return values == null ? List.of() : values;
    }

    /**
     * 付款期入模只保留骨架：期次/比例/金额/状态/缺口码；长条件原文由账本与 evidenceResolver 取证，
     * 禁止整段 conditions 塞进 P08/P09 拖慢生成。
     */
    private static String renderPaymentPlan(List<ContractPaymentPhase> phases) {
        StringBuilder out = new StringBuilder();
        for (ContractPaymentPhase p : phases) {
            if (p == null) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(safe(p.getPhase()))
                    .append('|')
                    .append(safe(p.getRatio()))
                    .append('|')
                    .append(safe(p.getAmount()))
                    .append('|')
                    .append(safe(p.getConditionStatus()))
                    .append('|')
                    .append(safe(p.getClaimStatus()))
                    .append('|')
                    .append(safe(p.getDispute()));
            if (p.getMissingEvidenceTypes() != null && !p.getMissingEvidenceTypes().isEmpty()) {
                out.append('|').append(String.join(",", p.getMissingEvidenceTypes()));
            }
            if (p.getConditionItems() != null && !p.getConditionItems().isEmpty()) {
                List<String> codes = new ArrayList<>();
                for (var item : p.getConditionItems()) {
                    if (item == null || !StringUtils.hasText(item.getCode())) {
                        continue;
                    }
                    codes.add(item.getCode()
                            + ":"
                            + (StringUtils.hasText(item.getProofStatus()) ? item.getProofStatus() : "UNPROVEN"));
                }
                if (!codes.isEmpty()) {
                    out.append('|').append(String.join(",", codes));
                }
            }
        }
        return out.toString();
    }

    private static String renderDisputes(List<CaseDisputeItem> disputes) {
        StringBuilder out = new StringBuilder();
        for (CaseDisputeItem d : disputes) {
            if (d == null) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(safe(d.getId())).append(':').append(safe(d.getTitle()));
        }
        return out.toString();
    }

    private static String renderAttachments(List<ResultInputSnapshot.AttachmentSlice> attachments) {
        StringBuilder out = new StringBuilder();
        for (ResultInputSnapshot.AttachmentSlice a : attachments) {
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(safe(a.fileName())).append('|').append(safe(a.classification()));
        }
        return out.toString();
    }

    private static List<String> criticalFacts(CaseOrganizeSnapshot organize) {
        if (organize == null || organize.getFacts() == null) {
            return List.of();
        }
        return organize.getFacts().stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .map(t -> t.length() <= 100 ? t : t.substring(0, 99) + "…")
                .limit(8)
                .toList();
    }

    private static List<String> evidenceAnchors(CaseOrganizeSnapshot organize) {
        if (organize == null || organize.getPaymentPhases() == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (ContractPaymentPhase p : organize.getPaymentPhases()) {
            if (p == null || p.getEvidenceFactIds() == null) {
                continue;
            }
            out.addAll(p.getEvidenceFactIds());
        }
        return out;
    }

    private static List<String> verifiedLaws(CaseAnalysisContext ctx) {
        if (ctx == null || ctx.getStatuteHits() == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (DocumentPanelItem item : ctx.getStatuteHits()) {
            if (item == null) {
                continue;
            }
            String title = StringUtils.hasText(item.getName()) ? item.getName() : item.getTitle();
            if (StringUtils.hasText(item.getArticleNo())) {
                title = (title == null ? "" : title) + item.getArticleNo();
            }
            if (StringUtils.hasText(title)) {
                out.add(title.trim());
            }
            if (out.size() >= 8) {
                break;
            }
        }
        return out;
    }

    private static List<String> caseSummaries(CaseAnalysisContext ctx) {
        if (ctx == null || ctx.getCaseHits() == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (DocumentPanelItem item : ctx.getCaseHits()) {
            if (item == null) {
                continue;
            }
            String summary = item.getSummary();
            if (!StringUtils.hasText(summary)) {
                summary = item.getTitle();
            }
            if (StringUtils.hasText(summary)) {
                out.add(clip(summary.trim(), 180));
            }
            if (out.size() >= 4) {
                break;
            }
        }
        return out;
    }

    private void flatten(Map<String, String> fields, Map<?, ?> payload) {
        for (Map.Entry<?, ?> e : payload.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
                continue;
            }
            String key = String.valueOf(e.getKey());
            Object value = e.getValue();
            if (value instanceof String s) {
                fields.put(key, s);
            } else {
                try {
                    fields.put(key, objectMapper.writeValueAsString(value));
                } catch (Exception ignored) {
                    fields.put(key, String.valueOf(value));
                }
            }
        }
    }

    private static String safe(String v) {
        return v == null ? "" : v.trim();
    }

    private static String clip(String v, int max) {
        return v.length() <= max ? v : v.substring(0, max);
    }
}
