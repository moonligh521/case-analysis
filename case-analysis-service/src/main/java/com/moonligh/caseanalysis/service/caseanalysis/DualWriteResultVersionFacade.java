package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.analysis.CaseResultVersionService;
import com.moonligh.caseanalysis.analysis.ResultVersion;
import com.moonligh.caseanalysis.analysis.TabResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport.PromoteDecision;
import java.util.Map;

/**
 * 快照晋升与结果版本表双写。versions 为空时只写快照，HTTP KEEP_OLD 文案不变。
 */
public class DualWriteResultVersionFacade {

    private final CaseResultVersionService versions;

    public DualWriteResultVersionFacade(CaseResultVersionService versions) {
        this.versions = versions;
    }

    public PromoteDecision evaluateAndApply(CaseAnalysisSessionDocument doc) {
        if (versions == null || doc == null) {
            return CaseAnalysisResultVersionSupport.evaluateAndApply(doc);
        }
        Map<String, ResultTabMeta> pendingMeta = doc.getPendingResultsMeta();
        Map<String, ResultTabMeta> currentMeta = doc.getResultsMeta();
        Integer pendingVersion = doc.getPendingResultVersion();
        String factRevision = DualWriteNodeRunFacade.factRevision(doc);
        PromoteDecision decision = CaseAnalysisResultVersionSupport.evaluateAndApply(doc);
        syncFull(doc.getSessionId(), factRevision, pendingVersion == null ? currentMeta : pendingMeta);
        return decision;
    }

    public PromoteDecision applySingleTab(CaseAnalysisSessionDocument doc, String tabKey) {
        if (versions == null || doc == null) {
            return CaseAnalysisResultVersionSupport.applySingleTab(doc, tabKey);
        }
        Map<String, ResultTabMeta> pendingMeta = doc.getPendingResultsMeta();
        PromoteDecision decision = CaseAnalysisResultVersionSupport.applySingleTab(doc, tabKey);
        String sessionId = doc.getSessionId();
        if (sessionId == null || sessionId.isBlank() || tabKey == null) {
            return decision;
        }
        ResultVersion published = versions.findPublishedVersion(sessionId).orElse(null);
        if (published == null) {
            return decision;
        }
        ResultTabMeta tab = pendingMeta == null ? null : pendingMeta.get(tabKey);
        versions.markTabResult(
                sessionId,
                published.version(),
                tabKey,
                toTabResult(tabKey, tab, published.sourceFactRevision()));
        versions.evaluate(sessionId, published.version());
        versions.publish(sessionId, published.version());
        return decision;
    }

    public void lockForRepair(String sessionId) {
        if (versions == null || sessionId == null || sessionId.isBlank()) {
            return;
        }
        int current = versions.currentVersion(sessionId);
        if (current > 0) {
            versions.lockForRepair(sessionId, current);
        }
    }

    public void unlockRepair(String sessionId) {
        if (versions != null && sessionId != null) {
            versions.unlockRepair(sessionId);
        }
    }

    private void syncFull(String sessionId, String factRevision, Map<String, ResultTabMeta> meta) {
        if (sessionId == null || sessionId.isBlank() || meta == null || meta.isEmpty()) {
            return;
        }
        ResultVersion candidate = versions.findOpenCandidate(sessionId, factRevision)
                .orElseGet(() -> versions.create(sessionId, factRevision));
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta tab = meta.get(key);
            if (tab == null) {
                continue;
            }
            versions.markTabResult(sessionId, candidate.version(), key, toTabResult(key, tab, factRevision));
        }
        versions.evaluate(sessionId, candidate.version());
        versions.publish(sessionId, candidate.version());
    }

    private static TabResult toTabResult(String tabCode, ResultTabMeta meta, String factRevision) {
        if (meta == null) {
            return new TabResult(tabCode, TabResult.GENERATING, null, null, factRevision, null);
        }
        String status = meta.getStatus();
        String output = meta.getRevisionId();
        if (CaseAnalysisResultVersionSupport.STATUS_NO_DATA.equals(status)) {
            return new TabResult(tabCode, TabResult.NO_DATA, null, meta.getNoDataReason(), factRevision, output);
        }
        if (CaseAnalysisResultVersionSupport.STATUS_BLOCKED.equals(status)) {
            return new TabResult(tabCode, TabResult.BLOCKED, null, meta.getErrorMessage(), factRevision, output);
        }
        if (CaseAnalysisResultVersionSupport.STATUS_FAILED.equals(status)
                || CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL.equals(status)) {
            return new TabResult(tabCode, TabResult.FAILED, status, meta.getErrorMessage(), factRevision, output);
        }
        if (CaseAnalysisResultVersionSupport.STATUS_GENERATING.equals(status)) {
            return new TabResult(tabCode, TabResult.GENERATING, null, null, factRevision, output);
        }
        return new TabResult(tabCode, TabResult.COMPLETED, null, null, factRevision, output);
    }
}
