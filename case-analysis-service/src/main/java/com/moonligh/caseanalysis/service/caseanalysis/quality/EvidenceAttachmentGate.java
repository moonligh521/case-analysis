package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 证据清单必须对应真实上传材料（律师 2.4 硬失败）。
 */
@Component
public class EvidenceAttachmentGate {

    /** 允许做包含匹配的最短名称长度 */
    private static final int MIN_CONTAINS_CHARS = 3;

    private final AttachmentLedgerResolver ledgerResolver;

    public EvidenceAttachmentGate(AttachmentLedgerResolver ledgerResolver) {
        this.ledgerResolver = ledgerResolver;
    }

    public void enforce(CaseAnalysisResults results, CaseSyncSnapshot sync, CaseGuardResult guard) {
        if (results == null || results.getEvidence() == null) {
            return;
        }
        Set<String> allowed = allowedNames(sync);
        if (allowed.isEmpty()) {
            return;
        }
        CaseAnalysisResults.EvidenceBlock ev = results.getEvidence();
        List<Map<String, Object>> existing = ev.getExisting() == null ? new ArrayList<>() : ev.getExisting();
        List<Map<String, Object>> kept = new ArrayList<>();
        List<Map<String, Object>> moved = new ArrayList<>();
        boolean invented = false;
        for (Map<String, Object> row : existing) {
            if (row == null) {
                continue;
            }
            String name = str(row.get("name"));
            if (!StringUtils.hasText(name) && !StringUtils.hasText(str(row.get("evidenceId")))) {
                continue;
            }
            if (isLedgerBacked(row, allowed)) {
                kept.add(row);
            } else {
                invented = true;
                Map<String, Object> copy = new java.util.LinkedHashMap<>(row);
                copy.put("purpose", str(copy.get("purpose")) + "（未匹配上传材料，已移入待收集）");
                moved.add(copy);
            }
        }
        ev.setExisting(kept);
        List<Map<String, Object>> toCollect =
                ev.getToCollect() == null ? new ArrayList<>() : new ArrayList<>(ev.getToCollect());
        toCollect.addAll(moved);
        ev.setToCollect(toCollect);
        AttachmentConsumptionLedger ledger = ledgerResolver.resolve(sync);
        boolean uploadedAsToCollect = ledger.uploadedListedAsToCollect(ev);
        ledger.seedEvidence(ev);
        if (uploadedAsToCollect) {
            addIssue(
                    guard,
                    "EVIDENCE_UPLOADED_AS_TO_COLLECT",
                    "BLOCK",
                    "evidence.toCollect",
                    "evidence",
                    "已上传附件被写入待收集，已改列入已具备证据",
                    "请重新生成证据清单");
        }
        if (invented) {
            addIssue(
                    guard,
                    "EVIDENCE_NOT_IN_UPLOADS",
                    "WARN",
                    "evidence.existing",
                    "evidence",
                    "存在未匹配上传材料的「已有证据」，已移入待收集",
                    "请核对附件后重新生成证据清单");
        }
    }

    static Set<String> allowedNames(CaseSyncSnapshot sync) {
        Set<String> out = new HashSet<>();
        if (sync == null || sync.getAttachmentDigest() == null) {
            return out;
        }
        for (String line : sync.getAttachmentDigest()) {
            if (!StringUtils.hasText(line)) {
                continue;
            }
            String n = line.trim();
            // AttachmentDigestBuilder 输出「【文件名】正文」；文件名本身常含括号，不能按括号切
            int close = n.indexOf('】');
            if (n.startsWith("【") && close > 1) {
                n = n.substring(1, close).trim();
            } else {
                // 兼容「文件名｜摘要」或纯文件名
                int cut = indexOfAny(n, '｜', '|', '：', ':');
                if (cut > 0) {
                    n = n.substring(0, cut).trim();
                }
            }
            String norm = normalize(n);
            if (StringUtils.hasText(norm)) {
                out.add(norm);
            }
        }
        return out;
    }

    static boolean isLedgerBacked(Map<String, Object> row, Set<String> allowed) {
        if (row == null) {
            return false;
        }
        if (StringUtils.hasText(str(row.get("evidenceId")))) {
            return true;
        }
        if (matchesUpload(str(row.get("name")), allowed) || matchesUpload(str(row.get("displayName")), allowed)) {
            return true;
        }
        String locator = str(row.get("locator"));
        int cut = locator.indexOf(':');
        if (cut > 0 && matchesUpload(locator.substring(0, cut), allowed)) {
            return true;
        }
        return false;
    }

    static boolean matchesUpload(String name, Set<String> allowed) {
        String n = normalize(name);
        if (!StringUtils.hasText(n) || allowed == null || allowed.isEmpty()) {
            return false;
        }
        if (allowed.contains(n)) {
            return true;
        }
        for (String a : allowed) {
            // 过短的一方做包含匹配易误放行（如「合同」命中「采购合同」）
            if (Math.min(a.length(), n.length()) < MIN_CONTAINS_CHARS) {
                continue;
            }
            if (a.contains(n) || n.contains(a)) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim().toLowerCase(Locale.ROOT);
        t = t.replaceAll("\\.(pdf|docx?|xlsx?|png|jpe?g|txt)$", "");
        // 模型转写文件名时括号常在全角/半角间摇摆，一律去掉再比
        t = t.replaceAll("[（）()\\[\\]【】《》〈〉]+", "");
        return t.replaceAll("[\\s　_\\-]+", "");
    }

    private static int indexOfAny(String s, char... chars) {
        int best = -1;
        for (char c : chars) {
            int i = s.indexOf(c);
            if (i >= 0 && (best < 0 || i < best)) {
                best = i;
            }
        }
        return best;
    }

    private static void addIssue(
            CaseGuardResult guard,
            String code,
            String severity,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard == null) {
            return;
        }
        guard.ensureMutableIssueLists();
        CaseGuardIssue issue = new CaseGuardIssue(code, severity, fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        guard.getIssues().add(message);
        if ("BLOCK".equalsIgnoreCase(severity)) {
            guard.setPassed(false);
            guard.setStatus("BLOCKED");
        } else {
            P11GuardStatus.apply(guard);
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
