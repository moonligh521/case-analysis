package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 新附件 → P0 补证任务匹配。文件名启发式；PARTY_IDENTITY 仅挂证不自动 RESOLVED。
 */
@Component
public class EvidenceSupplementMatcher {

    private static final Map<String, List<String>> CATEGORY_TOKENS = Map.of(
            "ACCEPTANCE", List.of("终验", "验收报告", "验收结论", "整改", "竣工验收"),
            "PAYMENT", List.of("流水", "对账", "付款", "转账", "银行回单", "支付凭证"),
            "INVOICE_DELIVERY", List.of("发票", "签收", "交付清单", "送货单"),
            "BREACH_DEMAND", List.of("催款", "律师函", "违约通知", "催告"),
            "PARTY_IDENTITY", List.of("营业执照", "信用代码", "签章", "身份证"));

    public record AttachmentHint(String attachmentId, String fileName) {}

    public record MatchResult(int resolved, int linked) {}

    public MatchResult matchAndResolve(CaseAnalysisSessionDocument doc, List<AttachmentHint> hints) {
        if (doc == null || doc.getEvidenceSupplementTasks() == null || hints == null || hints.isEmpty()) {
            return new MatchResult(0, 0);
        }
        int resolved = 0;
        int linked = 0;
        String revision = completionRevision(doc);
        for (EvidenceSupplementTask task : doc.getEvidenceSupplementTasks()) {
            if (task == null || !"PENDING".equalsIgnoreCase(task.getStatus())) {
                continue;
            }
            for (AttachmentHint hint : hints) {
                if (hint == null || !StringUtils.hasText(hint.attachmentId())) {
                    continue;
                }
                if (!matches(task, hint)) {
                    continue;
                }
                if (task.getEvidenceIds() == null) {
                    task.setEvidenceIds(new ArrayList<>());
                }
                if (!task.getEvidenceIds().contains(hint.attachmentId())) {
                    task.getEvidenceIds().add(hint.attachmentId());
                    linked++;
                }
                // 主体不得仅凭文件名放行
                if ("PARTY_IDENTITY".equalsIgnoreCase(task.getCategory())) {
                    continue;
                }
                task.setStatus("RESOLVED");
                task.setCompletionRevision(revision);
                task.setResolvedAt(Instant.now());
                task.setUnresolvedBindingReason(null);
                resolved++;
                markPendingChecks(doc, task);
                break;
            }
        }
        return new MatchResult(resolved, linked);
    }

    static boolean matches(EvidenceSupplementTask task, AttachmentHint hint) {
        String name = hint.fileName() == null ? "" : hint.fileName().toLowerCase(Locale.ROOT);
        String id = hint.attachmentId() == null ? "" : hint.attachmentId();
        if (task.getRequiredDocuments() != null) {
            for (String req : task.getRequiredDocuments()) {
                if (!StringUtils.hasText(req)) {
                    continue;
                }
                String token = req.trim().toLowerCase(Locale.ROOT);
                if (name.contains(token) || id.contains(token)) {
                    return true;
                }
            }
        }
        List<String> tokens = CATEGORY_TOKENS.getOrDefault(
                task.getCategory() == null ? "" : task.getCategory().toUpperCase(Locale.ROOT),
                List.of());
        for (String token : tokens) {
            if (name.contains(token.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static void markPendingChecks(CaseAnalysisSessionDocument doc, EvidenceSupplementTask task) {
        if (doc.getOrganize() == null || doc.getOrganize().getPendingCheckItems() == null) {
            return;
        }
        String cat = task.getCategory() == null ? "" : task.getCategory().toUpperCase(Locale.ROOT);
        for (PendingCheck p : doc.getOrganize().getPendingCheckItems()) {
            if (p == null) {
                continue;
            }
            String blob = ((p.getSemanticTopic() == null ? "" : p.getSemanticTopic())
                            + " "
                            + (p.getCategory() == null ? "" : p.getCategory())
                            + " "
                            + (p.getMessage() == null ? "" : p.getMessage()))
                    .toUpperCase(Locale.ROOT);
            boolean hit = switch (cat) {
                case "ACCEPTANCE" -> blob.contains("ACCEPT") || blob.contains("验收") || blob.contains("整改") || blob.contains("终验");
                case "PAYMENT" -> blob.contains("PAYMENT") || blob.contains("付款") || blob.contains("流水");
                case "INVOICE_DELIVERY" -> blob.contains("INVOICE") || blob.contains("发票");
                case "BREACH_DEMAND" -> blob.contains("BREACH") || blob.contains("催款") || blob.contains("违约");
                default -> false;
            };
            if (hit && (p.getStatus() == null || "PENDING".equalsIgnoreCase(p.getStatus()))) {
                p.setStatus("RESOLVED");
            }
            if (hit && task.getAffectedFactIds() != null && StringUtils.hasText(p.getCheckId())
                    && !task.getAffectedFactIds().contains(p.getCheckId())) {
                task.getAffectedFactIds().add(p.getCheckId());
            }
        }
    }

    private static String completionRevision(CaseAnalysisSessionDocument doc) {
        if (StringUtils.hasText(doc.getRetrievalRunId())) {
            return doc.getRetrievalRunId();
        }
        if (doc.getOrganizeRev() != null) {
            return "org-" + doc.getOrganizeRev();
        }
        return "match-" + Instant.now().toEpochMilli();
    }
}
