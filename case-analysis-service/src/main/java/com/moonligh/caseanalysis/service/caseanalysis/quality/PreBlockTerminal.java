package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.util.StringUtils;

/**
 * P03 前置阻断终态：写根节点 blockedCode/blockedNode/manualTaskIds/terminalStatus，禁止伪装异常中断。
 */
public final class PreBlockTerminal {

    public static final String TERMINAL_MANUAL_VERIFY = "MANUAL_VERIFY_REQUIRED";
    public static final String TERMINAL_EVIDENCE = "EVIDENCE_REQUIRED";
    public static final String TERMINAL_QUALITY = "QUALITY_REPAIR_REQUIRED";

    private PreBlockTerminal() {}

    public static void apply(CaseAnalysisSessionDocument doc, String readinessCode) {
        if (doc == null) {
            return;
        }
        String code = StringUtils.hasText(readinessCode) ? readinessCode.trim() : TERMINAL_MANUAL_VERIFY;
        doc.setPublishable(false);
        doc.setPublishStatus("BLOCKED");
        doc.setBlockedCode(code);
        doc.setBlockedNode("P03");
        doc.setTerminalStatus(code);
        doc.setManualTaskIds(collectManualTaskIds(doc));
        if (doc.getErrorMessage() == null || doc.getErrorMessage().isBlank()) {
            doc.setErrorMessage("P03 前置阻断：" + code + "，请完成人工核验/补证后再启动下游");
        }
    }

    public static void clearIfReady(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return;
        }
        if (TERMINAL_MANUAL_VERIFY.equals(doc.getTerminalStatus())
                || TERMINAL_EVIDENCE.equals(doc.getTerminalStatus())
                || TERMINAL_QUALITY.equals(doc.getTerminalStatus())
                || "MANUAL_VERIFY_REQUIRED".equals(doc.getBlockedCode())
                || "EVIDENCE_REQUIRED".equals(doc.getBlockedCode())
                || "QUALITY_REPAIR_REQUIRED".equals(doc.getBlockedCode())) {
            doc.setBlockedCode(null);
            doc.setBlockedNode(null);
            doc.setTerminalStatus(null);
            doc.setManualTaskIds(new ArrayList<>());
            doc.setPublishStatus("DRAFT");
            doc.setErrorMessage(null);
        }
    }

    private static List<String> collectManualTaskIds(CaseAnalysisSessionDocument doc) {
        Set<String> ids = new LinkedHashSet<>();
        if (doc.getPartyIdentityTasks() != null) {
            for (PartyIdentityVerificationTask t : doc.getPartyIdentityTasks()) {
                if (t != null
                        && StringUtils.hasText(t.getTaskId())
                        && t.getStatus() == PartyVerificationStatus.PENDING_MANUAL) {
                    ids.add(t.getTaskId());
                }
            }
        }
        if (doc.getEvidenceSupplementTasks() != null) {
            for (EvidenceSupplementTask t : doc.getEvidenceSupplementTasks()) {
                if (t != null
                        && StringUtils.hasText(t.getTaskId())
                        && "PENDING".equalsIgnoreCase(t.getStatus())) {
                    ids.add(t.getTaskId());
                }
            }
        }
        return ids.stream().collect(Collectors.toCollection(ArrayList::new));
    }
}
