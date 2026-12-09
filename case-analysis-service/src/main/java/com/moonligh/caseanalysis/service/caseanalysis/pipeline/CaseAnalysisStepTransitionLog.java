package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSourceTagger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/** 案情分析 ①～④ 各步过渡日志（入参/出参摘要，便于排查）。 */
@Log4j2
final class CaseAnalysisStepTransitionLog {

    private static final int TEXT_PREVIEW = 240;
    private static final int RAW_PREVIEW = 500;

    private CaseAnalysisStepTransitionLog() {}

    // ---- ① 同步案情 ----

    static void logSyncCompleted(String sessionId, SyncRunReq req, CaseSyncSnapshot snap) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("summary", preview(snap == null ? null : snap.getSummary()));
        body.put("analysisFocus", preview(snap == null ? null : snap.getAnalysisFocus()));
        body.put("court", snap == null ? null : snap.getCourt());
        body.put("judge", snap == null ? null : snap.getJudge());
        body.put("attachmentCount", packCount(req));
        body.put("attachmentPacks", packSummaries(req));
        body.put("attachmentDigest", digestPreview(snap == null ? null : snap.getAttachmentDigest()));
        log.info("案情分析 ①同步案情完成 → 待进入②梳理 sessionId={} detail={}", sessionId, toJson(body));
    }

    // ---- ② 案情梳理 ----

    static void logOrganizeInput(String sessionId, CaseSyncSnapshot sync) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("userInput", organizeInputBody(sync));
        body.put("attachmentOcrDigestCount", sync == null || sync.getAttachmentDigest() == null
                ? 0
                : sync.getAttachmentDigest().size());
        body.put("attachmentOcrDigestPreview", digestPreview(sync == null ? null : sync.getAttachmentDigest()));
        log.info("案情分析 ②案情梳理 P03 入参摘要 sessionId={} detail={}", sessionId, toJson(body));
    }

    static void logOrganizeCompleted(String sessionId, CaseOrganizeSnapshot snap) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = organizeOutputBody(snap);
        body.put("sessionId", sessionId);
        log.info("案情分析 ②案情梳理完成 → 前端第2步 sessionId={} organize={}", sessionId, toJson(body));
    }

    // ---- ③ 争议焦点 ----

    static void logDisputeInput(String sessionId, DisputeInputView inputView) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        if (inputView != null) {
            body.put("causeName", inputView.getCauseName());
            body.put("causeCode", inputView.getCauseCode());
            body.put("parties", inputView.getParties());
            body.put("factBulletsCount", size(inputView.getFactBullets()));
            body.put("factBullets", bulletPreview(inputView.getFactBullets()));
            body.put("claimBulletsCount", size(inputView.getClaimBullets()));
            body.put("claimBullets", bulletPreview(inputView.getClaimBullets()));
            body.put("conflictsCount", size(inputView.getConflicts()));
            body.put("conflicts", bulletPreview(inputView.getConflicts()));
        }
        log.info("案情分析 ③争议焦点开始 P04 入参 sessionId={} input={}", sessionId, toJson(body));
    }

    static void logDisputeP04Completed(String sessionId, List<CaseDisputeItem> candidates) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("count", candidates == null ? 0 : candidates.size());
        body.put("disputes", disputeSummaries(candidates, false));
        log.info("案情分析 P04 候选焦点 sessionId={} detail={}", sessionId, toJson(body));
    }

    static void logDisputeRetrieval(String sessionId, List<Map<String, Object>> retrievalByDispute) {
        if (!log.isInfoEnabled()) {
            return;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        if (retrievalByDispute != null) {
            for (Map<String, Object> row : retrievalByDispute) {
                if (row == null) {
                    continue;
                }
                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("id", row.get("id"));
                summary.put("title", row.get("title"));
                summary.put("query", preview(String.valueOf(row.get("query"))));
                summary.put("hits", hitCounts(row.get("hits")));
                rows.add(summary);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("retrievalCount", rows.size());
        body.put("retrievals", rows);
        log.info("案情分析 ③争议焦点检索完成 sessionId={} detail={}", sessionId, toJson(body));
    }

    static void logDisputeCompleted(String sessionId, List<CaseDisputeItem> disputes) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("count", disputes == null ? 0 : disputes.size());
        body.put("disputes", disputeSummaries(disputes, true));
        log.info("案情分析 ③争议焦点完成 → 前端第3步 sessionId={} detail={}", sessionId, toJson(body));
    }

    // ---- ④ 法律意见成果 ----

    static void logResultsInput(String sessionId, CaseAnalysisContext ctx) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("retrievalRunId", ctx == null ? null : ctx.getRetrievalRunId());
        body.put("regenTab", regenTabLabel(ctx == null ? null : ctx.getRegenTabCode()));
        body.put("statuteHits", hitItemCount(ctx == null ? null : ctx.getStatuteHits()));
        body.put("caseHits", hitItemCount(ctx == null ? null : ctx.getCaseHits()));
        if (ctx != null && ctx.getDoc() != null && ctx.getDoc().getOrganize() != null) {
            CaseOrganizeSnapshot org = ctx.getDoc().getOrganize();
            body.put("causeOfAction", org.getCauseOfAction());
            body.put("causeCode", org.getCauseCode());
        }
        body.put("disputesCount", ctx == null || ctx.getDoc() == null || ctx.getDoc().getDisputes() == null
                ? 0
                : ctx.getDoc().getDisputes().size());
        body.put("disputeTitles", disputeTitles(ctx == null || ctx.getDoc() == null ? null : ctx.getDoc().getDisputes()));
        log.info("案情分析 ④法律意见开始 五成果入参 sessionId={} detail={}", sessionId, toJson(body));
    }

    static void logResultsCompleted(
            String sessionId, CaseAnalysisResults results, CaseGuardResult guard, Integer regenTabCode) {
        if (!log.isInfoEnabled()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", sessionId);
        body.put("regenTab", regenTabLabel(regenTabCode));
        body.put("results", resultsSummary(results));
        body.put("guardPassed", guard == null ? null : guard.getPassed());
        body.put("guardStatus", guard == null ? null : guard.getStatus());
        body.put("guardIssuesCount", guard == null || guard.getIssues() == null ? 0 : guard.getIssues().size());
        body.put("guardIssues", guard == null || guard.getIssues() == null ? List.of() : guard.getIssues());
        log.info("案情分析 ④法律意见完成 → 前端第4步 sessionId={} detail={}", sessionId, toJson(body));
    }

    // ---- helpers ----

    private static Map<String, Object> organizeInputBody(CaseSyncSnapshot sync) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", preview(sync == null ? null : sync.getSummary()));
        body.put("analysisFocus", preview(sync == null ? null : sync.getAnalysisFocus()));
        body.put("court", sync == null ? null : sync.getCourt());
        body.put("judge", sync == null ? null : sync.getJudge());
        body.put("attachmentDigest", digestPreview(sync == null ? null : sync.getAttachmentDigest()));
        return body;
    }

    private static Map<String, Object> organizeOutputBody(CaseOrganizeSnapshot snap) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("plaintiffs", snap == null ? List.of() : snap.getPlaintiffs());
        body.put("defendants", snap == null ? List.of() : snap.getDefendants());
        body.put("thirdParties", snap == null ? List.of() : snap.getThirdParties());
        body.put("causeOfAction", snap == null ? null : snap.getCauseOfAction());
        body.put("causeCode", snap == null ? null : snap.getCauseCode());
        body.put("causeFullPath", snap == null ? null : snap.getCauseFullPath());
        body.put("causeMatchStatus", snap == null ? null : snap.getCauseMatchStatus());
        body.put("factsCount", snap == null || snap.getFacts() == null ? 0 : snap.getFacts().size());
        body.put("facts", factSummaries(snap));
        body.put("paymentPhaseCount", snap == null || snap.getPaymentPhases() == null ? 0 : snap.getPaymentPhases().size());
        body.put("paymentPhasePartialCount", snap == null || snap.getPaymentPhases() == null ? 0
                : snap.getPaymentPhases().stream().filter(p -> p != null && "PARTIAL".equalsIgnoreCase(p.getStatus())).count());
        body.put("pendingChecksCount", snap == null || snap.getPendingChecks() == null ? 0 : snap.getPendingChecks().size());
        body.put("pendingChecks", snap == null ? List.of() : snap.getPendingChecks());
        body.put("claimsCount", snap == null || snap.getClaims() == null ? 0 : snap.getClaims().size());
        body.put("claims", snap == null ? List.of() : snap.getClaims());
        return body;
    }

    private static Map<String, Object> resultsSummary(CaseAnalysisResults results) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (results == null) {
            return out;
        }
        CaseAnalysisResults.LawApplyBlock law = results.getLawApply();
        if (law != null) {
            out.put("lawApplyStatutes", law.getStatutes() == null ? 0 : law.getStatutes().size());
            out.put("lawApplyCases", law.getCases() == null ? 0 : law.getCases().size());
            out.put("lawApplyEmptyHint", law.getEmptyHint());
        }
        CaseAnalysisResults.OpinionBlock opinion = results.getOpinion();
        if (opinion != null) {
            out.put("opinionTitle", opinion.getTitle());
            out.put("opinionSections", opinion.getSections() == null ? 0 : opinion.getSections().size());
        }
        CaseAnalysisResults.EvidenceBlock evidence = results.getEvidence();
        if (evidence != null) {
            out.put("evidenceExisting", evidence.getExisting() == null ? 0 : evidence.getExisting().size());
            out.put("evidenceToCollect", evidence.getToCollect() == null ? 0 : evidence.getToCollect().size());
        }
        CaseAnalysisResults.JudgmentBlock judgment = results.getJudgment();
        if (judgment != null) {
            out.put("judgmentNote", preview(judgment.getNote()));
            out.put("judgmentSupportingFactors", size(judgment.getSupportingFactors()));
            out.put("judgmentUnfavorableFactors", size(judgment.getUnfavorableFactors()));
            out.put("judgmentSimilarCases", judgment.getSimilarCases() == null ? 0 : judgment.getSimilarCases().size());
        }
        CaseAnalysisResults.ExtendBlock extend = results.getExtend();
        if (extend != null) {
            out.put("extendItems", extend.getItems() == null ? 0 : extend.getItems().size());
            out.put("extendQuestions", extend.getQuestions() == null ? 0 : extend.getQuestions().size());
        }
        return out;
    }

    private static List<Map<String, Object>> disputeSummaries(List<CaseDisputeItem> items, boolean withElaboration) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (items == null) {
            return out;
        }
        int i = 0;
        for (CaseDisputeItem item : items) {
            if (item == null) {
                continue;
            }
            i++;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("no", i);
            row.put("id", item.getId());
            row.put("title", item.getTitle());
            row.put("disputeType", item.getDisputeType());
            row.put("retrievalQuery", preview(item.getRetrievalQuery()));
            if (withElaboration) {
                row.put("elaboration", preview(item.getElaboration()));
            }
            out.add(row);
        }
        return out;
    }

    private static List<String> disputeTitles(List<CaseDisputeItem> disputes) {
        List<String> titles = new ArrayList<>();
        if (disputes == null) {
            return titles;
        }
        for (CaseDisputeItem d : disputes) {
            if (d != null && StringUtils.hasText(d.getTitle())) {
                titles.add(d.getTitle());
            }
        }
        return titles;
    }

    private static List<String> bulletPreview(List<String> bullets) {
        List<String> out = new ArrayList<>();
        if (bullets == null) {
            return out;
        }
        for (String b : bullets) {
            out.add(preview(b));
        }
        return out;
    }

    private static Map<String, Object> hitCounts(Object hits) {
        Map<String, Object> counts = new LinkedHashMap<>();
        if (!(hits instanceof Map<?, ?> map)) {
            counts.put("statutes", 0);
            counts.put("cases", 0);
            return counts;
        }
        Object statutes = map.get("statutes");
        Object cases = map.get("cases");
        counts.put("statutes", statutes instanceof List<?> l ? l.size() : 0);
        counts.put("cases", cases instanceof List<?> l ? l.size() : 0);
        return counts;
    }

    private static int hitItemCount(List<DocumentPanelItem> hits) {
        return hits == null ? 0 : hits.size();
    }

    private static String regenTabLabel(Integer regenTabCode) {
        if (regenTabCode == null) {
            return "ALL";
        }
        CaseAnalysisResultTabEnum tab = CaseAnalysisResultTabEnum.getByCode(regenTabCode);
        return tab == null ? String.valueOf(regenTabCode) : tab.name();
    }

    private static int packCount(SyncRunReq req) {
        return req == null || req.getAttachmentPacks() == null ? 0 : req.getAttachmentPacks().size();
    }

    private static List<Map<String, Object>> packSummaries(SyncRunReq req) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (req == null || req.getAttachmentPacks() == null) {
            return out;
        }
        for (AttachmentSyncPack pack : req.getAttachmentPacks()) {
            if (pack == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("attachmentId", pack.getAttachmentId());
            row.put("fileName", pack.getFileName());
            row.put("source", pack.getSource());
            row.put("quality", pack.getQuality());
            row.put("materialCardVersion", pack.getMaterialCardVersion());
            row.put("materialCardCacheHit", pack.getMaterialCardCacheHit());
            row.put("materialCardStatus", pack.getMaterialCardStatus());
            row.put("factPackChars", pack.getFactPackJson() == null ? 0 : pack.getFactPackJson().length());
            row.put("factPackPaymentPhaseCount", factPackPaymentPhaseCount(pack.getFactPackJson()));
            row.put("bodyChars", pack.getBodyChars());
            row.put("bodyPreview", preview(pack.getBody()));
            out.add(row);
        }
        return out;
    }

    private static int occurrences(String value, String needle) {
        if (!StringUtils.hasText(value) || !StringUtils.hasText(needle)) return 0;
        int count = 0, from = 0;
        while ((from = value.indexOf(needle, from)) >= 0) { count++; from += needle.length(); }
        return count;
    }

    /** 观测必须按 FactPack JSON 结构计数，不能用字符串匹配 phase。 */
    private static int factPackPaymentPhaseCount(String raw) {
        if (!StringUtils.hasText(raw)) return 0;
        try {
            var terms = new ObjectMapper().readTree(raw).path("transaction").path("paymentTerms");
            return terms.isArray() ? terms.size() : 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static List<Map<String, Object>> factSummaries(CaseOrganizeSnapshot snap) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (snap == null || snap.getFacts() == null) {
            return out;
        }
        int i = 0;
        for (String fact : snap.getFacts()) {
            i++;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("no", i);
            if (StringUtils.hasText(fact)) {
                var tagged = EvidenceSourceTagger.parse(fact);
                row.put("source", tagged.kind() == null ? null : tagged.kind().label());
                row.put("text", preview(tagged.text()));
            } else {
                row.put("source", null);
                row.put("text", "");
            }
            out.add(row);
        }
        return out;
    }

    private static String digestPreview(List<String> digests) {
        if (digests == null || digests.isEmpty()) {
            return "";
        }
        String joined = String.join("\n---\n", digests);
        return preview(joined);
    }

    private static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }

    private static String preview(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= TEXT_PREVIEW) {
            return t;
        }
        return t.substring(0, TEXT_PREVIEW) + "…(" + t.length() + "字)";
    }

    private static String previewRaw(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String t = raw.trim().replaceAll("\\s+", " ");
        if (t.length() <= RAW_PREVIEW) {
            return t;
        }
        return t.substring(0, RAW_PREVIEW) + "…";
    }

    private static String toJson(Object o) {
        try {
            return new ObjectMapper().writeValueAsString(o);
        } catch (JsonProcessingException e) {
            return String.valueOf(o);
        }
    }
}
