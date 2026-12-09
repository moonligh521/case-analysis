package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P09 证据清单分片：每片一个附件或一组短附件台账 + 关联 pending checks。
 * 载荷禁止争点全文、完整类案或 OCR 正文。
 */
@Component
public class EvidenceShardPlanner {

    private static final int SHORT_GROUP_CHARS = 400;

    public List<ResultShard> plan(ResultInputSnapshot input, int maxChars) {
        ResultInputSnapshot in = input == null
                ? new ResultInputSnapshot("", Map.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of())
                : input;
        int limit = Math.max(256, (int) (Math.max(1, maxChars) * 0.85));
        List<ResultInputSnapshot.AttachmentSlice> attachments = in.attachments();
        List<String> pending = in.pendingChecks();

        List<ResultShard> shards = new ArrayList<>();
        if (attachments.isEmpty()) {
            shards.add(buildShard("evidence-0", List.of(), "attachmentLedger=", pending, limit));
            return List.copyOf(shards);
        }

        List<ResultInputSnapshot.AttachmentSlice> buffer = new ArrayList<>();
        int bufferChars = 0;
        int seq = 0;
        for (ResultInputSnapshot.AttachmentSlice att : attachments) {
            if (att == null || !StringUtils.hasText(att.fileName())) {
                continue;
            }
            int cost = estimate(att);
            boolean alone = cost > SHORT_GROUP_CHARS || bufferChars + cost > limit;
            if (!buffer.isEmpty() && (alone || bufferChars + cost > SHORT_GROUP_CHARS)) {
                shards.add(buildShard("evidence-" + seq++, buffer, joinLedger(buffer), pending, limit));
                buffer = new ArrayList<>();
                bufferChars = 0;
            }
            buffer.add(att);
            bufferChars += cost;
            if (alone && buffer.size() == 1) {
                shards.add(buildShard("evidence-" + seq++, buffer, joinLedger(buffer), pending, limit));
                buffer = new ArrayList<>();
                bufferChars = 0;
            }
        }
        if (!buffer.isEmpty()) {
            shards.add(buildShard("evidence-" + seq, buffer, joinLedger(buffer), pending, limit));
        }
        return List.copyOf(shards);
    }

    private static ResultShard buildShard(
            String shardId,
            List<ResultInputSnapshot.AttachmentSlice> attachments,
            String ledgerBody,
            List<String> pendingChecks,
            int limit) {
        StringBuilder body = new StringBuilder();
        body.append("contextVersion=P09-SHARD-V1\n");
        body.append("attachmentLedger=").append(ledgerBody == null ? "" : ledgerBody).append('\n');
        List<String> relatedPending = relatedPending(attachments, pendingChecks);
        if (!relatedPending.isEmpty()) {
            body.append("pendingChecks=").append(String.join(" | ", relatedPending)).append('\n');
        }
        body.append("rules=禁止注入争点全文、类案全文或 OCR 正文；仅输出本片附件台账与待补证。\n");
        String payload = body.toString();
        if (payload.length() > limit) {
            payload = payload.substring(0, limit);
        }
        // 防御：确保禁用字段不会混入
        if (payload.contains("disputes=") || payload.contains("ocrBody=") || payload.contains("caseFullText=")) {
            throw new IllegalStateException("EVIDENCE_SHARD_FORBIDDEN_FIELD");
        }
        List<String> ids = attachments.stream()
                .map(a -> StringUtils.hasText(a.attachmentId()) ? a.attachmentId() : a.fileName())
                .filter(StringUtils::hasText)
                .toList();
        return new ResultShard(shardId, "attachment:" + shardId, payload, payload.length(), List.of(), List.of(), Map.of(), ids);
    }

    private static List<String> relatedPending(
            List<ResultInputSnapshot.AttachmentSlice> attachments, List<String> pendingChecks) {
        if (pendingChecks == null || pendingChecks.isEmpty()) {
            return List.of();
        }
        if (attachments == null || attachments.isEmpty()) {
            return pendingChecks.stream().filter(StringUtils::hasText).limit(8).toList();
        }
        // 短附件组分片默认附带全局 pending，保证补证动作不丢
        return pendingChecks.stream().filter(StringUtils::hasText).map(String::trim).limit(8).toList();
    }

    private static int estimate(ResultInputSnapshot.AttachmentSlice att) {
        int n = 0;
        if (att.fileName() != null) {
            n += att.fileName().length();
        }
        if (att.ledgerSummary() != null) {
            n += att.ledgerSummary().length();
        }
        return Math.max(32, n);
    }

    private static String joinLedger(List<ResultInputSnapshot.AttachmentSlice> attachments) {
        StringBuilder out = new StringBuilder();
        for (ResultInputSnapshot.AttachmentSlice a : attachments) {
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(safe(a.fileName()))
                    .append('|')
                    .append(safe(a.classification()))
                    .append('|')
                    .append(safe(a.ledgerSummary()));
        }
        return out.toString();
    }

    private static String safe(String v) {
        return v == null ? "" : v.trim();
    }
}
