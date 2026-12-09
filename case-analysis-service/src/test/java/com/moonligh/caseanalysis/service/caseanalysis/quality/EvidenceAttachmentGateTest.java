package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;

class EvidenceAttachmentGateTest {

    private static CaseSyncSnapshot syncFromRealDigest(String... fileNames) {
        SyncRunReq req = new SyncRunReq();
        List<AttachmentSyncPack> packs = new ArrayList<>();
        for (String fileName : fileNames) {
            AttachmentSyncPack pack = new AttachmentSyncPack();
            pack.setFileName(fileName);
            pack.setBody("催款对账：对方实际应付总金额1,452,803.00元；对方逾期未支付总金额1,016,962.10元。");
            packs.add(pack);
        }
        req.setAttachmentPacks(packs);
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(AttachmentDigestBuilder.build(req));
        return sync;
    }

    /** 文件名自带全角括号时，不得被 digest 的分隔符切断而误判为「未匹配上传材料」。 */
    @Test
    void keepsEvidenceWhoseFileNameContainsFullWidthParentheses() {
        String fileName = "催款项目信息表（合肥某公司）苏州创科.xlsx";
        CaseSyncSnapshot sync = syncFromRealDigest(fileName);

        assertTrue(EvidenceAttachmentGate.matchesUpload(fileName, EvidenceAttachmentGate.allowedNames(sync)));
    }

    /** 文件名自带半角括号的同类场景。 */
    @Test
    void keepsEvidenceWhoseFileNameContainsHalfWidthParentheses() {
        String fileName = "酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf";
        CaseSyncSnapshot sync = syncFromRealDigest(fileName);

        assertTrue(EvidenceAttachmentGate.matchesUpload(fileName, EvidenceAttachmentGate.allowedNames(sync)));
    }

    @Test
    void stillRejectsInventedEvidenceAgainstRealDigest() {
        CaseSyncSnapshot sync = syncFromRealDigest("催款项目信息表（合肥某公司）苏州创科.xlsx", "采购合同.pdf");

        assertFalse(EvidenceAttachmentGate.matchesUpload("伪造的银行流水", EvidenceAttachmentGate.allowedNames(sync)));
    }

    @Test
    void keepsLedgerBackedMatrixEvidenceEvenWhenDisplayNameIsNotAFilename() {
        CaseSyncSnapshot sync = syncFromRealDigest("催款项目信息表（合肥某公司）苏州创科.xlsx", "采购合同.pdf");
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> matrixRow = new LinkedHashMap<>();
        matrixRow.put("evidenceId", "ev-support");
        matrixRow.put("name", "证据-ev-support");
        matrixRow.put("displayName", "证据-ev-support");
        matrixRow.put("locator", "采购合同.pdf:p.1");
        results.getEvidence().setExisting(new ArrayList<>(List.of(matrixRow)));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        new EvidenceAttachmentGate(new AttachmentLedgerResolver(new CaseAnalysisClosureProperties()))
                .enforce(results, sync, guard);
        assertEquals(1, results.getEvidence().getExisting().size());
        assertEquals("ev-support", results.getEvidence().getExisting().get(0).get("evidenceId"));
        assertTrue(Boolean.TRUE.equals(guard.getPassed())
                || guard.getIssueItems().stream().noneMatch(i -> "EVIDENCE_NOT_IN_UPLOADS".equals(i.getCode())));
    }

    @Test
    void movesInventedEvidenceToCollect() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("采购合同.pdf｜摘要", "验收单.pdf"));
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> real = new LinkedHashMap<>();
        real.put("name", "采购合同");
        real.put("purpose", "证明价款");
        Map<String, Object> fake = new LinkedHashMap<>();
        fake.put("name", "伪造的银行流水");
        fake.put("purpose", "证明付款");
        results.getEvidence().setExisting(new ArrayList<>(List.of(real, fake)));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        new EvidenceAttachmentGate(new AttachmentLedgerResolver(new CaseAnalysisClosureProperties()))
                .enforce(results, sync, guard);
        assertEquals(1, results.getEvidence().getExisting().size());
        assertTrue(results.getEvidence().getToCollect().stream()
                .anyMatch(m -> String.valueOf(m.get("name")).contains("伪造")));
        assertTrue(
                Boolean.TRUE.equals(guard.getPassed()),
                "已把虚构已有证据移入待收集后，不得再 BLOCK 发布");
        assertTrue(guard.getIssueItems().stream()
                .anyMatch(i -> "EVIDENCE_NOT_IN_UPLOADS".equals(i.getCode())
                        && "WARN".equalsIgnoreCase(i.getSeverity())));
    }

    @Test
    void writingIssueOntoImmutableIssuesListDoesNotThrow() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("采购合同.pdf｜摘要"));
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> fake = new LinkedHashMap<>();
        fake.put("name", "伪造的银行流水");
        fake.put("purpose", "证明付款");
        results.getEvidence().setExisting(new ArrayList<>(List.of(fake)));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setIssues(List.of("seed-from-model"));
        guard.setIssueItems(List.of());
        new EvidenceAttachmentGate(new AttachmentLedgerResolver(new CaseAnalysisClosureProperties()))
                .enforce(results, sync, guard);
        assertTrue(Boolean.TRUE.equals(guard.getPassed()));
        assertTrue(guard.getIssues().stream().anyMatch(m -> m.contains("未匹配上传材料")));
    }
}
