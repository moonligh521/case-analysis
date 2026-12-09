package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P08 法律意见分片规划：先按付款期分组，无付款期的争点按 issue 分组；超 {@code maxChars * 0.85} 继续拆分。
 */
@Component
public class OpinionShardPlanner {

    private static final int MAX_CRITICAL_FACTS = 5;
    private static final int MAX_CASE_SUMMARIES = 2;

    public List<ResultShard> plan(ResultInputSnapshot input, int maxChars) {
        ResultInputSnapshot in = input == null
                ? new ResultInputSnapshot("", Map.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of())
                : input;
        int limit = Math.max(256, (int) (Math.max(1, maxChars) * 0.85));

        Map<String, ContractPaymentPhase> phasesByNo = new LinkedHashMap<>();
        for (ContractPaymentPhase phase : in.paymentPhases()) {
            if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                continue;
            }
            phasesByNo.put(phase.getPhase().trim(), phase);
        }

        Map<String, List<CaseDisputeItem>> byPhase = new LinkedHashMap<>();
        Map<String, List<CaseDisputeItem>> byIssue = new LinkedHashMap<>();
        for (CaseDisputeItem dispute : in.disputes()) {
            if (dispute == null) {
                continue;
            }
            List<String> phaseNos = dispute.getPaymentPhaseNos();
            if (phaseNos != null && !phaseNos.isEmpty()) {
                for (String phaseNo : phaseNos) {
                    if (!StringUtils.hasText(phaseNo)) {
                        continue;
                    }
                    byPhase.computeIfAbsent(phaseNo.trim(), k -> new ArrayList<>()).add(dispute);
                }
            } else {
                String issueKey = StringUtils.hasText(dispute.getIssueCode())
                        ? dispute.getIssueCode().trim()
                        : (StringUtils.hasText(dispute.getId()) ? dispute.getId().trim() : "issue-unknown");
                byIssue.computeIfAbsent(issueKey, k -> new ArrayList<>()).add(dispute);
            }
        }

        // 期次无争点时仍输出期次分片，保证付款条件状态进入意见。
        for (String phaseNo : phasesByNo.keySet()) {
            byPhase.computeIfAbsent(phaseNo, k -> new ArrayList<>());
        }

        List<ResultShard> shards = new ArrayList<>();
        int seq = 0;
        for (Map.Entry<String, List<CaseDisputeItem>> entry : byPhase.entrySet()) {
            seq = appendGroupShards(
                    shards,
                    seq,
                    "payment:" + entry.getKey(),
                    List.of(entry.getKey()),
                    entry.getValue(),
                    phasesByNo.get(entry.getKey()),
                    in,
                    limit);
        }
        for (Map.Entry<String, List<CaseDisputeItem>> entry : byIssue.entrySet()) {
            seq = appendGroupShards(
                    shards, seq, "issue:" + entry.getKey(), List.of(), entry.getValue(), null, in, limit);
        }
        if (shards.isEmpty()) {
            shards.add(buildShard("shard-0", "all", List.of(), List.of(), null, in.disputes(), in, limit));
        }
        return List.copyOf(shards);
    }

    private static int appendGroupShards(
            List<ResultShard> out,
            int seq,
            String groupKey,
            List<String> phaseNos,
            List<CaseDisputeItem> disputes,
            ContractPaymentPhase phase,
            ResultInputSnapshot in,
            int limit) {
        List<CaseDisputeItem> remaining = new ArrayList<>(disputes == null ? List.of() : disputes);
        if (remaining.isEmpty()) {
            out.add(buildShard("shard-" + seq, groupKey, phaseNos, List.of(), phase, List.of(), in, limit));
            return seq + 1;
        }
        while (!remaining.isEmpty()) {
            List<CaseDisputeItem> batch = new ArrayList<>();
            List<String> issueIds = new ArrayList<>();
            while (!remaining.isEmpty()) {
                CaseDisputeItem next = remaining.get(0);
                List<CaseDisputeItem> trial = new ArrayList<>(batch);
                trial.add(next);
                ResultShard candidate =
                        buildShard("shard-" + seq, groupKey, phaseNos, issueIdsOf(trial), phase, trial, in, limit);
                if (!batch.isEmpty() && candidate.estimatedChars() > limit) {
                    break;
                }
                remaining.remove(0);
                batch.add(next);
                issueIds.clear();
                issueIds.addAll(issueIdsOf(batch));
                if (candidate.estimatedChars() > limit && batch.size() == 1) {
                    // 单争点仍超限：强制成片，避免死循环
                    break;
                }
            }
            out.add(buildShard("shard-" + seq, groupKey, phaseNos, issueIdsOf(batch), phase, batch, in, limit));
            seq++;
        }
        return seq;
    }

    private static ResultShard buildShard(
            String shardId,
            String groupKey,
            List<String> phaseNos,
            List<String> issueIds,
            ContractPaymentPhase phase,
            List<CaseDisputeItem> disputes,
            ResultInputSnapshot in,
            int limit) {
        StringBuilder body = new StringBuilder();
        body.append("contextVersion=P08-SHARD-V1\n");
        body.append("groupKey=").append(groupKey).append('\n');
        Map<String, PaymentConditionStatus> statuses = new LinkedHashMap<>();
        if (phase != null) {
            body.append("phase=").append(safe(phase.getPhase())).append('\n');
            // 单期分片：该期条款全文必须入模（意见要对照触发条件）；其它期次不在本片。
            if (StringUtils.hasText(phase.getConditions())) {
                body.append("clause=").append(phase.getConditions().trim()).append('\n');
            }
            if (StringUtils.hasText(phase.getDueRule())) {
                body.append("dueRule=").append(clip(phase.getDueRule(), 160)).append('\n');
            }
            body.append("ratio=").append(safe(phase.getRatio())).append('\n');
            body.append("amount=").append(safe(phase.getAmount())).append('\n');
            PaymentConditionStatus status = phase.conditionStatusEnum();
            if (status == null) {
                status = PaymentConditionStatus.UNPROVEN;
            }
            body.append("conditionStatus=").append(status.name()).append('\n');
            if (phase.getConditionItems() != null) {
                for (var item : phase.getConditionItems()) {
                    if (item == null || !StringUtils.hasText(item.getCode())) {
                        continue;
                    }
                    body.append("conditionItem=")
                            .append(item.getCode())
                            .append(':')
                            .append(StringUtils.hasText(item.getProofStatus()) ? item.getProofStatus() : "UNPROVEN")
                            .append('\n');
                }
            }
            if (phase.getMissingEvidenceTypes() != null && !phase.getMissingEvidenceTypes().isEmpty()) {
                body.append("missingEvidence=")
                        .append(String.join(",", phase.getMissingEvidenceTypes()))
                        .append('\n');
            }
            statuses.put(safe(phase.getPhase()), status);
        }
        List<String> facts = take(in.criticalFacts(), MAX_CRITICAL_FACTS);
        if (!facts.isEmpty()) {
            body.append("criticalFacts=").append(String.join(" | ", facts)).append('\n');
        }
        if (!in.evidenceAnchors().isEmpty()) {
            body.append("evidenceAnchors=")
                    .append(String.join(" | ", take(in.evidenceAnchors(), MAX_CRITICAL_FACTS)))
                    .append('\n');
        }
        if (!in.verifiedLaws().isEmpty()) {
            body.append("verifiedLaws=").append(String.join(" | ", in.verifiedLaws())).append('\n');
        }
        List<String> cases = take(in.caseSummaries(), MAX_CASE_SUMMARIES);
        if (!cases.isEmpty()) {
            body.append("caseSummaries=").append(String.join(" | ", cases)).append('\n');
        }
        if (disputes != null) {
            for (CaseDisputeItem d : disputes) {
                if (d == null) {
                    continue;
                }
                body.append("dispute=")
                        .append(safe(d.getId()))
                        .append(':')
                        .append(safe(d.getTitle()))
                        .append('|')
                        .append(clip(d.getElaboration(), 220))
                        .append('\n');
            }
        }
        String payload = body.toString();
        if (payload.length() > limit && limit > 64) {
            payload = softTrimKeepingClause(payload, limit);
        }
        return new ResultShard(
                shardId, groupKey, payload, payload.length(), phaseNos, issueIds, statuses, List.of());
    }

    /** 超预算时先砍类案/事实/争点阐述，保留 phase+clause 行，避免「该期全文」被硬截断。 */
    private static String softTrimKeepingClause(String payload, int limit) {
        if (payload.length() <= limit) {
            return payload;
        }
        String[] lines = payload.split("\n", -1);
        List<String> kept = new ArrayList<>();
        List<String> soft = new ArrayList<>();
        for (String line : lines) {
            if (line.startsWith("criticalFacts=")
                    || line.startsWith("caseSummaries=")
                    || line.startsWith("dispute=")
                    || line.startsWith("evidenceAnchors=")
                    || line.startsWith("verifiedLaws=")) {
                soft.add(line);
            } else {
                kept.add(line);
            }
        }
        StringBuilder out = new StringBuilder(String.join("\n", kept));
        for (String line : soft) {
            if (out.length() + 1 + line.length() > limit) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append('\n');
            }
            out.append(line);
        }
        String result = out.toString();
        if (result.length() > limit) {
            // 仍超：只砍尾部软内容；若整段（含 clause）仍超限则保留到 limit（极端长条款）。
            result = result.substring(0, limit);
        }
        return result;
    }

    private static List<String> issueIdsOf(List<CaseDisputeItem> disputes) {
        Set<String> ids = new LinkedHashSet<>();
        for (CaseDisputeItem d : disputes) {
            if (d == null) {
                continue;
            }
            if (StringUtils.hasText(d.getId())) {
                ids.add(d.getId().trim());
            } else if (StringUtils.hasText(d.getIssueCode())) {
                ids.add(d.getIssueCode().trim());
            }
        }
        return List.copyOf(ids);
    }

    private static List<String> take(List<String> values, int n) {
        if (values == null || values.isEmpty() || n <= 0) {
            return List.of();
        }
        return values.stream().filter(StringUtils::hasText).limit(n).toList();
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String clip(String value, int max) {
        String v = safe(value);
        return v.length() <= max ? v : v.substring(0, max);
    }
}
