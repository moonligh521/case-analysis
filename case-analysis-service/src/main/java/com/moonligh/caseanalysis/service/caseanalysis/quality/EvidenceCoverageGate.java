package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P09 合并后覆盖门禁：已确认附件须有证据记录；PENDING_VERIFY 须有待核动作；P03 待核项须映射补证。
 */
@Component
public class EvidenceCoverageGate {

    public record CoverageVerdict(boolean passed, List<String> failures) {
        public CoverageVerdict {
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public static CoverageVerdict pass() {
            return new CoverageVerdict(true, List.of());
        }

        public static CoverageVerdict fail(List<String> failures) {
            return new CoverageVerdict(false, failures);
        }
    }

    public CoverageVerdict evaluate(
            List<ResultInputSnapshot.AttachmentSlice> attachments,
            CaseAnalysisResults.EvidenceBlock evidence,
            List<String> p03PendingChecks) {
        List<String> failures = new ArrayList<>();
        CaseAnalysisResults.EvidenceBlock block =
                evidence == null ? new CaseAnalysisResults.EvidenceBlock() : evidence;
        List<Map<String, Object>> existing = block.getExisting() == null ? List.of() : block.getExisting();
        List<Map<String, Object>> toCollect = block.getToCollect() == null ? List.of() : block.getToCollect();

        if (attachments != null) {
            for (ResultInputSnapshot.AttachmentSlice att : attachments) {
                if (att == null || !StringUtils.hasText(att.fileName())) {
                    continue;
                }
                String classification = att.classification() == null ? "" : att.classification().trim();
                if (isConfirmed(classification)) {
                    if (!listed(existing, att)) {
                        failures.add("MISSING_ATTACHMENT_EVIDENCE:" + att.fileName());
                    }
                } else if (isPendingVerify(classification)) {
                    if (!hasPendingAction(existing, toCollect, att)) {
                        failures.add("MISSING_PENDING_VERIFY_ACTION:" + att.fileName());
                    }
                }
            }
        }

        if (p03PendingChecks != null) {
            for (String check : p03PendingChecks) {
                if (!StringUtils.hasText(check)) {
                    continue;
                }
                if (!mapsToBuZheng(toCollect, check)) {
                    failures.add("MISSING_PENDING_CHECK_SUPPLEMENT:" + check.trim());
                }
            }
        }

        return failures.isEmpty() ? CoverageVerdict.pass() : CoverageVerdict.fail(failures);
    }

    public void enforce(
            List<ResultInputSnapshot.AttachmentSlice> attachments,
            CaseAnalysisResults.EvidenceBlock evidence,
            List<String> p03PendingChecks) {
        CoverageVerdict verdict = evaluate(attachments, evidence, p03PendingChecks);
        if (!verdict.passed()) {
            throw new IllegalStateException(
                    "EVIDENCE_COVERAGE_FAILED: " + String.join("; ", verdict.failures()));
        }
    }

    private static boolean isConfirmed(String classification) {
        String c = classification.toUpperCase(Locale.ROOT);
        return "已具备证据".equals(classification)
                || "CONFIRMED".equals(c)
                || "CONSUMED".equals(c);
    }

    private static boolean isPendingVerify(String classification) {
        String c = classification.toUpperCase(Locale.ROOT);
        return "待核验".equals(classification)
                || "PENDING_VERIFY".equals(c)
                || "TO_VERIFY".equals(c);
    }

    private static boolean listed(List<Map<String, Object>> rows, ResultInputSnapshot.AttachmentSlice att) {
        String wantName = EvidenceAttachmentGate.normalize(att.fileName());
        String wantId = att.attachmentId() == null ? "" : att.attachmentId().trim();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            String name = row.get("name") == null ? "" : String.valueOf(row.get("name"));
            String attachmentId =
                    row.get("attachmentId") == null ? "" : String.valueOf(row.get("attachmentId")).trim();
            if (EvidenceAttachmentGate.matchesUpload(name, java.util.Set.of(wantName))
                    || (!wantId.isBlank() && wantId.equals(attachmentId))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPendingAction(
            List<Map<String, Object>> existing,
            List<Map<String, Object>> toCollect,
            ResultInputSnapshot.AttachmentSlice att) {
        if (listed(existing, att)) {
            for (Map<String, Object> row : existing) {
                if (row == null) {
                    continue;
                }
                String name = row.get("name") == null ? "" : String.valueOf(row.get("name"));
                if (!EvidenceAttachmentGate.matchesUpload(
                        name, java.util.Set.of(EvidenceAttachmentGate.normalize(att.fileName())))) {
                    continue;
                }
                String action = str(row.get("action")) + str(row.get("purpose")) + str(row.get("status"));
                if (containsPendingHint(action)) {
                    return true;
                }
            }
        }
        for (Map<String, Object> row : toCollect) {
            if (row == null) {
                continue;
            }
            String blob = str(row.get("name")) + str(row.get("purpose")) + str(row.get("action"));
            String file = att.fileName() == null ? "" : att.fileName();
            if ((file.isBlank() || blob.contains(file) || containsPendingHint(blob))
                    && containsPendingHint(blob)) {
                return true;
            }
            if (blob.toLowerCase(Locale.ROOT).contains("pending") || blob.contains("待核")) {
                return true;
            }
        }
        return false;
    }

    private static boolean mapsToBuZheng(List<Map<String, Object>> toCollect, String check) {
        String needle = check.trim().toLowerCase(Locale.ROOT);
        for (Map<String, Object> row : toCollect) {
            if (row == null) {
                continue;
            }
            String blob = (str(row.get("name")) + " " + str(row.get("purpose")) + " " + str(row.get("action")))
                    .toLowerCase(Locale.ROOT);
            if (blob.contains("补证")
                    || blob.contains("待补")
                    || blob.contains(needle)
                    || blob.contains("pending")) {
                if (blob.contains(needle) || blob.contains("补证") || blob.contains("待补")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsPendingHint(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("待核")
                || t.contains("pending")
                || t.contains("核验")
                || t.contains("补证")
                || t.contains("待补");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
