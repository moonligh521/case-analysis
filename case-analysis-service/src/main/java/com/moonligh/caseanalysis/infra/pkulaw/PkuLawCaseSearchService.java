package com.moonligh.caseanalysis.infra.pkulaw;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 北大法宝案例检索：优先语义 MCP，再按标题补全法院认为/裁判结果等详情。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class PkuLawCaseSearchService {

    private final PkuLawProperties properties;
    private final PkuLawMcpClient mcpClient;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<PkuLawCaseArchiveService> caseArchiveService;
    private final PkuLawQueryCache queryCache;

    public List<DocumentPanelItem> searchCases(String query) {
        if (!properties.isEnabled() || !StringUtils.hasText(query)) {
            return List.of();
        }
        String q = query.trim();
        return queryCache.getOrLoad("case:search", q, () -> searchCasesUncached(q));
    }

    private List<DocumentPanelItem> searchCasesUncached(String q) {
        List<DocumentPanelItem> hits = List.of();
        try {
            hits = searchSemantic(q);
        } catch (Exception e) {
            log.warn("北大法宝语义案例检索失败: {}", e.getMessage());
        }
        if (hits.isEmpty()) {
            try {
                hits = searchKeyword(q);
            } catch (Exception e) {
                log.warn("北大法宝关键词案例检索失败: {}", e.getMessage());
                return List.of();
            }
        }
        List<DocumentPanelItem> enriched = enrichDetails(hits);
        maybeArchive(enriched);
        return limit(enriched);
    }

    /**
     * 裁判预测专用：结构化限定同院、民事一审判决书。只走一次关键词工具，
     * 不与法律适用的全国相似类案池混用。
     */
    public List<DocumentPanelItem> searchJudgmentSamples(String shortQuery, String court) {
        return searchByCourt(shortQuery, court, Math.max(1, properties.getJudgmentSampleTopK()), "裁判预测样本");
    }

    /**
     * 用法宝 {@code get_case_list} 的 {@code Court} 硬筛同院案例（短 Fulltext + 判决书）。
     * 供裁判预测样本与类案本院路共用；失败返回空列表不抛错。
     */
    public List<DocumentPanelItem> searchByCourt(String shortQuery, String court, int topK, String logLabel) {
        if (!properties.isEnabled() || !StringUtils.hasText(shortQuery) || !StringUtils.hasText(court)) {
            return List.of();
        }
        Map<String, Object> caseInput = new LinkedHashMap<>();
        caseInput.put("Fulltext", shortenKeywordQuery(shortQuery));
        caseInput.put("Court", court.trim());
        caseInput.put("DocumentAttr", List.of("判决书"));
        if (StringUtils.hasText(properties.getJudgmentSampleCaseClassName())) {
            caseInput.put("CaseClassName", properties.getJudgmentSampleCaseClassName().trim());
        }
        appendSameCourtDateFilter(caseInput);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("caseInput", caseInput);
        String label = StringUtils.hasText(logLabel) ? logLabel : "同院检索";
        log.info("北大法宝 [{}] tool={} caseInput={}", label, properties.getCaseKeywordTool(), caseInput);
        try {
            JsonNode result = mcpClient.callTool(
                    properties.getCaseKeywordUrl(), properties.getCaseKeywordTool(), args);
            List<DocumentPanelItem> hits = parseCases(PkuLawMcpClient.extractTextContent(result));
            List<DocumentPanelItem> enriched = enrichDetails(hits);
            maybeArchive(enriched);
            return limit(enriched, Math.max(1, topK));
        } catch (Exception e) {
            log.warn("北大法宝{}失败: {}", label, e.getMessage());
            return List.of();
        }
    }

    private void appendSameCourtDateFilter(Map<String, Object> caseInput) {
        int years = properties.getSameCourtYears();
        if (years <= 0) {
            return;
        }
        LocalDate start = LocalDate.now().minusYears(years);
        caseInput.put(
                "StartLastInstanceDate",
                start.getYear() + "." + start.getMonthValue() + "." + start.getDayOfMonth());
    }

    private void maybeArchive(List<DocumentPanelItem> enriched) {
        if (caseArchiveService == null) {
            return;
        }
        PkuLawCaseArchiveService archive = caseArchiveService.getIfAvailable();
        if (archive != null) {
            archive.archiveHitsAsync(enriched);
        }
    }

    private List<DocumentPanelItem> searchSemantic(String query) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put(properties.getCaseSemanticTextField(), query);
        args.put("size", Math.max(1, properties.getCaseTopK()));
        log.info("北大法宝 [检索] 案例 strategy=semantic tool={} textField={}",
                properties.getCaseSemanticTool(), properties.getCaseSemanticTextField());
        JsonNode result = mcpClient.callTool(
                properties.getCaseSemanticUrl(),
                properties.getCaseSemanticTool(),
                args);
        return parseCases(PkuLawMcpClient.extractTextContent(result));
    }

    private List<DocumentPanelItem> searchKeyword(String query) {
        Map<String, Object> caseInput = new LinkedHashMap<>();
        caseInput.put("Fulltext", query);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("caseInput", caseInput);
        log.info("北大法宝 [检索] 案例 strategy=keyword tool={} caseInput={}",
                properties.getCaseKeywordTool(), caseInput);
        JsonNode result = mcpClient.callTool(
                properties.getCaseKeywordUrl(),
                properties.getCaseKeywordTool(),
                args);
        return parseCases(PkuLawMcpClient.extractTextContent(result));
    }

    private List<DocumentPanelItem> searchKeywordByTitle(String title) {
        Map<String, Object> caseInput = new LinkedHashMap<>();
        caseInput.put("Title", shortenTitle(title));
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("caseInput", caseInput);
        log.info("北大法宝 [检索] 案例 strategy=keyword-by-title tool={} caseInput={}",
                properties.getCaseKeywordTool(), caseInput);
        JsonNode result = mcpClient.callTool(
                properties.getCaseKeywordUrl(),
                properties.getCaseKeywordTool(),
                args);
        return parseCases(PkuLawMcpClient.extractTextContent(result));
    }

    private List<DocumentPanelItem> enrichDetails(List<DocumentPanelItem> hits) {
        if (hits == null || hits.isEmpty()) {
            return List.of();
        }
        List<DocumentPanelItem> out = new ArrayList<>();
        int remainingDetailLookups = Math.max(0, properties.getCaseDetailEnrichMax());
        for (DocumentPanelItem hit : hits) {
            if (hit == null) {
                continue;
            }
            if (hasDetail(hit)) {
                out.add(hit);
                continue;
            }
            if (remainingDetailLookups <= 0 || !StringUtils.hasText(hit.getTitle())) {
                out.add(hit);
                continue;
            }
            try {
                // 案号比标题唯一；工具要求把它作为 caseInput.Title 传入。
                String locator = StringUtils.hasText(hit.getCaseNo()) ? hit.getCaseNo() : hit.getTitle();
                List<DocumentPanelItem> detailList = searchKeywordByTitle(locator);
                DocumentPanelItem matched = pickBest(detailList, locator);
                if (matched != null) {
                    out.add(merge(hit, matched));
                } else {
                    out.add(hit);
                }
            } catch (Exception e) {
                log.warn("案例详情补全失败 title={}: {}", hit.getTitle(), e.getMessage());
                out.add(hit);
            }
            remainingDetailLookups--;
        }
        return out;
    }

    private static boolean hasDetail(DocumentPanelItem item) {
        return StringUtils.hasText(item.getCourtOpinion())
                || StringUtils.hasText(item.getJudgmentResult());
    }

    private static DocumentPanelItem pickBest(List<DocumentPanelItem> list, String title) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        for (DocumentPanelItem it : list) {
            if (it == null || !StringUtils.hasText(it.getTitle())) {
                continue;
            }
            if (title.equals(it.getTitle()) || title.contains(it.getTitle()) || it.getTitle().contains(title)) {
                return it;
            }
        }
        return list.get(0);
    }

    private static DocumentPanelItem merge(DocumentPanelItem base, DocumentPanelItem detail) {
        DocumentPanelItem out = DocumentPanelItem.referenceCase(
                firstNonBlank(detail.getTitle(), base.getTitle()),
                firstNonBlank(detail.getCaseNo(), base.getCaseNo()),
                firstNonBlank(detail.getSummary(), base.getSummary()),
                base.getRelevance());
        out.setCourt(firstNonBlank(detail.getCourt(), base.getCourt()));
        out.setDecisionDate(firstNonBlank(detail.getDecisionDate(), base.getDecisionDate()));
        out.setIssueDate(firstNonBlank(detail.getIssueDate(), base.getIssueDate()));
        out.setDocType(firstNonBlank(detail.getDocType(), base.getDocType()));
        out.setCourtOpinion(firstNonBlank(detail.getCourtOpinion(), base.getCourtOpinion()));
        out.setJudgmentResult(firstNonBlank(detail.getJudgmentResult(), base.getJudgmentResult()));
        out.setUrl(firstNonBlank(detail.getUrl(), base.getUrl()));
        out.setCauseName(firstNonBlank(detail.getCauseName(), base.getCauseName()));
        out.setCaseType(firstNonBlank(detail.getCaseType(), base.getCaseType()));
        out.setProcedureName(firstNonBlank(detail.getProcedureName(), base.getProcedureName()));
        out.setTrialProcess(firstNonBlank(detail.getTrialProcess(), base.getTrialProcess()));
        out.setPlaintiffClaims(firstNonBlank(detail.getPlaintiffClaims(), base.getPlaintiffClaims()));
        out.setDefenseViewpoint(firstNonBlank(detail.getDefenseViewpoint(), base.getDefenseViewpoint()));
        out.setCaseOverview(firstNonBlank(detail.getCaseOverview(), base.getCaseOverview()));
        if (detail.getStaff() != null && !detail.getStaff().isEmpty()) {
            out.setStaff(detail.getStaff());
        } else {
            out.setStaff(base.getStaff());
        }
        if (detail.getCitedLawItems() != null && !detail.getCitedLawItems().isEmpty()) {
            out.setCitedLawItems(detail.getCitedLawItems());
        } else {
            out.setCitedLawItems(base.getCitedLawItems());
        }
        if (detail.getParties() != null && !detail.getParties().isEmpty()) {
            out.setParties(detail.getParties());
        } else {
            out.setParties(base.getParties());
        }
        out.setScore(base.getScore() != null ? base.getScore() : detail.getScore());
        if (!StringUtils.hasText(out.getSummary()) && StringUtils.hasText(out.getCourtOpinion())) {
            String op = out.getCourtOpinion();
            out.setSummary(op.length() > 500 ? op.substring(0, 500) + "…" : op);
        }
        if (!StringUtils.hasText(out.getCaseOverview()) && StringUtils.hasText(out.getSummary())) {
            out.setCaseOverview(out.getSummary());
        }
        return out;
    }

    private static String firstNonBlank(String a, String b) {
        return StringUtils.hasText(a) ? a : b;
    }

    private static String shortenTitle(String title) {
        String t = title.trim();
        return t.replace("一审民事判决书", "")
                .replace("民事一审民事判决书", "")
                .replace("二审民事判决书", "")
                .trim();
    }

    /** 关键词工具不接收长案情；保留前几个有区分度的词即可。 */
    private static String shortenKeywordQuery(String query) {
        String normalized = query.replaceAll("[：:；;，,\\n\\r]+", " ").replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 120) {
            return normalized;
        }
        return normalized.substring(0, 120).trim();
    }

    List<DocumentPanelItem> parseCases(String raw) {
        List<DocumentPanelItem> out = new ArrayList<>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        String text = raw.trim();
        try {
            JsonNode root = objectMapper.readTree(text);
            collectCases(root, out);
            if (!out.isEmpty()) {
                return out;
            }
        } catch (Exception ignored) {
            // 非 JSON
        }
        int i = text.indexOf('{');
        int j = text.lastIndexOf('}');
        if (i >= 0 && j > i) {
            try {
                collectCases(objectMapper.readTree(text.substring(i, j + 1)), out);
            } catch (Exception ignored) {
                // ignore
            }
        }
        if (out.isEmpty()) {
            String summary = text.length() > 500 ? text.substring(0, 500) + "…" : text;
            out.add(DocumentPanelItem.referenceCase("北大法宝检索结果", null, summary, null));
        }
        return out;
    }

    private void collectCases(JsonNode node, List<DocumentPanelItem> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode n : node) {
                maybeAddCase(n, out);
                if (n.isObject() || n.isArray()) {
                    collectCases(n, out);
                }
            }
            return;
        }
        if (node.isObject()) {
            for (String key : List.of("cases", "data", "Data", "list", "items", "results", "records", "caseList", "result")) {
                if (node.has(key)) {
                    collectCases(node.get(key), out);
                }
            }
            maybeAddCase(node, out);
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> e = fields.next();
                if (e.getValue().isArray() || e.getValue().isObject()) {
                    String k = e.getKey().toLowerCase();
                    if (k.contains("case") || k.contains("list") || k.contains("data") || k.contains("result")) {
                        collectCases(e.getValue(), out);
                    }
                }
            }
        }
    }

    private void maybeAddCase(JsonNode n, List<DocumentPanelItem> out) {
        if (n == null || !n.isObject()) {
            return;
        }
        String title = firstText(n, "Title", "title", "caseTitle", "caseName", "name", "文书标题", "案件名称");
        String caseNo = firstText(n, "CaseFlag", "caseNo", "case_no", "case_number", "ah", "案号", "caseNumber");
        String court = firstText(n, "Court", "court", "courthouse_name", "承办法院");
        String decisionDate = firstText(n, "LastInstanceDate", "decision_date", "decisionDate", "date", "审结日期");
        String issueDate = firstText(n, "IssueDate", "issue_date", "issueDate", "公布日期", "下发日期");
        String courtOpinion = firstText(n, "Identified", "identified", "courtOpinion", "opinion", "法院认为");
        String judgmentResult = firstText(n, "RefereeResult", "referee_result", "judgmentResult", "result", "裁判结果");
        String docType = normalizeDocType(firstText(n, "doc_type", "DocumentAttr", "documentAttr", "文书类型"));
        String url = firstUrl(n);
        String overview = firstText(n, "Ascertain", "ascertain", "summary", "abstract", "gist", "裁判要旨");
        String trialProcess = firstText(n, "TrialAfter");
        String plaintiffClaims = firstText(n, "PlaintiffClaims");
        String defenseViewpoint = firstText(n, "DefenseViewpoint");
        String causeName = firstCause(n);
        String caseType = firstText(n, "CaseClassName", "case_type", "caseType", "案件类型");
        String procedureName = firstProcedure(n, caseType);
        List<CaseStaff> staff = firstStaff(n);
        List<String> citedLawItems = splitLawLines(firstText(n, "RefereeBasis", "referee_basis", "cited_laws"));
        // MCP 的 AgentDic 仅包含代理人。补充从审理经过/标题可可靠识别的当事人，
        // 以免前端将代理人误当作完整的当事人信息。
        List<CaseParty> parties = PkuLawPartyParser.merge(firstParties(n), title, trialProcess);
        String summary = overview;
        if (!StringUtils.hasText(summary) && StringUtils.hasText(courtOpinion)) {
            summary = courtOpinion;
        }
        if (!StringUtils.hasText(title) && !StringUtils.hasText(caseNo)
                && !StringUtils.hasText(summary) && !StringUtils.hasText(courtOpinion)) {
            return;
        }
        if (!StringUtils.hasText(title)) {
            title = StringUtils.hasText(caseNo) ? caseNo : "参考案例";
        }
        if (StringUtils.hasText(summary) && summary.length() > 800) {
            summary = summary.substring(0, 800) + "…";
        }
        for (DocumentPanelItem exist : out) {
            if (title.equals(exist.getTitle())
                    && ((caseNo == null && exist.getCaseNo() == null)
                    || (caseNo != null && caseNo.equals(exist.getCaseNo())))) {
                mergeInto(exist, court, decisionDate, issueDate, docType, courtOpinion, judgmentResult, url, summary,
                        causeName, caseType, procedureName, staff, citedLawItems,
                        parties, trialProcess, plaintiffClaims, defenseViewpoint, overview);
                return;
            }
        }
        DocumentPanelItem item = DocumentPanelItem.referenceCase(title, caseNo, summary, null);
        item.setCourt(court);
        item.setDecisionDate(decisionDate);
        item.setIssueDate(issueDate);
        item.setDocType(docType);
        item.setCourtOpinion(trimText(courtOpinion));
        item.setJudgmentResult(trimText(judgmentResult));
        item.setUrl(url);
        item.setCauseName(causeName);
        item.setCaseType(caseType);
        item.setProcedureName(procedureName);
        item.setStaff(staff);
        item.setCitedLawItems(citedLawItems);
        item.setParties(parties);
        item.setTrialProcess(trimText(trialProcess));
        item.setPlaintiffClaims(trimText(plaintiffClaims));
        item.setDefenseViewpoint(trimText(defenseViewpoint));
        item.setCaseOverview(trimText(overview));
        if (n.has("score") && n.get("score").isNumber()) {
            item.setScore(n.get("score").asDouble());
        }
        out.add(item);
    }

    private static String firstCause(JsonNode n) {
        String direct = firstText(n, "cause_of_action", "Cause", "cause", "cause_name", "案由", "CaseCause");
        if (StringUtils.hasText(direct)) {
            return direct;
        }
        JsonNode cat = n.get("Category");
        if (cat != null && cat.isArray() && !cat.isEmpty()) {
            String leaf = cat.get(cat.size() - 1).asText();
            if (StringUtils.hasText(leaf)) {
                return leaf.trim();
            }
        }
        return null;
    }

    private static String firstProcedure(JsonNode n, String caseType) {
        JsonNode trial = n.has("TrialStep") ? n.get("TrialStep") : n.get("trial_step");
        if (trial != null && trial.isArray() && !trial.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode t : trial) {
                String s = t.asText();
                if (!StringUtils.hasText(s)) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append("、");
                }
                sb.append(s.trim());
            }
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        String single = firstText(n, "TrialStep", "procedure", "procedure_name", "审理程序");
        if (StringUtils.hasText(single)) {
            return single;
        }
        if (StringUtils.hasText(caseType) && caseType.contains("执行")) {
            return "执行";
        }
        return null;
    }

    private static List<CaseStaff> firstStaff(JsonNode n) {
        List<String> names = new ArrayList<>();
        JsonNode dic = n.has("JudgeDic") ? n.get("JudgeDic") : n.get("judges");
        if (dic != null && dic.isArray()) {
            for (JsonNode j : dic) {
                String s = j.asText();
                if (StringUtils.hasText(s)) {
                    names.add(s.trim());
                }
            }
        }
        if (names.isEmpty()) {
            String judge = firstText(n, "Judge", "presiding_judge", "审判人员");
            if (StringUtils.hasText(judge)) {
                for (String p : judge.split("[,，、\\s]+")) {
                    if (StringUtils.hasText(p)) {
                        names.add(p.trim());
                    }
                }
            }
        }
        List<CaseStaff> out = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            int role = i == 0 ? CaseStaff.ROLE_PRESIDING : CaseStaff.ROLE_MEMBER;
            out.add(CaseStaff.of(role, names.get(i)));
        }
        return out;
    }

    private static List<String> splitLawLines(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String line : raw.replace("\r", "").split("\n")) {
            if (StringUtils.hasText(line)) {
                out.add(line.trim());
            }
        }
        return out;
    }

    private static List<CaseParty> firstParties(JsonNode n) {
        List<CaseParty> out = new ArrayList<>();
        JsonNode agents = n.get("AgentDic");
        if (agents != null && agents.isArray()) {
            for (JsonNode x : agents) {
                String s = x.asText();
                if (!StringUtils.hasText(s)) {
                    continue;
                }
                String raw = s.trim();
                String name = raw;
                String detail = null;
                int hash = raw.indexOf('#');
                if (hash > 0) {
                    name = raw.substring(0, hash).trim();
                    detail = raw.substring(hash + 1).trim();
                }
                out.add(CaseParty.of(CaseParty.ROLE_AGENT, name, detail));
            }
        }
        return out;
    }

    private static void mergeInto(DocumentPanelItem exist,
                                  String court,
                                  String decisionDate,
                                  String issueDate,
                                  String docType,
                                  String courtOpinion,
                                  String judgmentResult,
                                  String url,
                                  String summary,
                                  String causeName,
                                  String caseType,
                                  String procedureName,
                                  List<CaseStaff> staff,
                                  List<String> citedLawItems,
                                  List<CaseParty> parties,
                                  String trialProcess,
                                  String plaintiffClaims,
                                  String defenseViewpoint,
                                  String overview) {
        if (!StringUtils.hasText(exist.getCourt()) && StringUtils.hasText(court)) {
            exist.setCourt(court);
        }
        if (!StringUtils.hasText(exist.getDecisionDate()) && StringUtils.hasText(decisionDate)) {
            exist.setDecisionDate(decisionDate);
        }
        if (!StringUtils.hasText(exist.getIssueDate()) && StringUtils.hasText(issueDate)) {
            exist.setIssueDate(issueDate);
        }
        if (!StringUtils.hasText(exist.getDocType()) && StringUtils.hasText(docType)) {
            exist.setDocType(docType);
        }
        if (!StringUtils.hasText(exist.getCourtOpinion()) && StringUtils.hasText(courtOpinion)) {
            exist.setCourtOpinion(trimText(courtOpinion));
        }
        if (!StringUtils.hasText(exist.getJudgmentResult()) && StringUtils.hasText(judgmentResult)) {
            exist.setJudgmentResult(trimText(judgmentResult));
        }
        if (!StringUtils.hasText(exist.getUrl()) && StringUtils.hasText(url)) {
            exist.setUrl(url);
        }
        if (!StringUtils.hasText(exist.getSummary()) && StringUtils.hasText(summary)) {
            exist.setSummary(summary);
        }
        if (!StringUtils.hasText(exist.getCauseName()) && StringUtils.hasText(causeName)) {
            exist.setCauseName(causeName);
        }
        if (!StringUtils.hasText(exist.getCaseType()) && StringUtils.hasText(caseType)) {
            exist.setCaseType(caseType);
        }
        if (!StringUtils.hasText(exist.getProcedureName()) && StringUtils.hasText(procedureName)) {
            exist.setProcedureName(procedureName);
        }
        if ((exist.getStaff() == null || exist.getStaff().isEmpty()) && staff != null && !staff.isEmpty()) {
            exist.setStaff(staff);
        }
        if ((exist.getCitedLawItems() == null || exist.getCitedLawItems().isEmpty())
                && citedLawItems != null && !citedLawItems.isEmpty()) {
            exist.setCitedLawItems(citedLawItems);
        }
        if ((exist.getParties() == null || exist.getParties().isEmpty())
                && parties != null && !parties.isEmpty()) {
            exist.setParties(parties);
        }
        if (!StringUtils.hasText(exist.getTrialProcess()) && StringUtils.hasText(trialProcess)) {
            exist.setTrialProcess(trimText(trialProcess));
        }
        if (!StringUtils.hasText(exist.getPlaintiffClaims()) && StringUtils.hasText(plaintiffClaims)) {
            exist.setPlaintiffClaims(trimText(plaintiffClaims));
        }
        if (!StringUtils.hasText(exist.getDefenseViewpoint()) && StringUtils.hasText(defenseViewpoint)) {
            exist.setDefenseViewpoint(trimText(defenseViewpoint));
        }
        if (!StringUtils.hasText(exist.getCaseOverview()) && StringUtils.hasText(overview)) {
            exist.setCaseOverview(trimText(overview));
        }
    }

    private static String normalizeDocType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "判决";
        }
        String v = raw.trim();
        if (v.contains("判决")) {
            return "判决";
        }
        if (v.contains("裁定")) {
            return "裁定";
        }
        if (v.contains("调解")) {
            return "调解";
        }
        return v.replace("书", "");
    }

    private static String firstUrl(JsonNode n) {
        String url = firstText(n, "url", "Url");
        if (!StringUtils.hasText(url)) {
            return null;
        }
        // 关键词接口常返回 markdown 链接
        int l = url.indexOf('(');
        int r = url.lastIndexOf(')');
        if (url.contains("[") && l >= 0 && r > l) {
            return url.substring(l + 1, r).trim();
        }
        return url;
    }

    private static String trimText(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        return text.trim();
    }

    private static String firstText(JsonNode n, String... fields) {
        for (String f : fields) {
            if (!n.has(f) || n.get(f).isNull()) {
                continue;
            }
            JsonNode v = n.get(f);
            if (v.isArray() && !v.isEmpty()) {
                String s = v.get(0).asText();
                if (StringUtils.hasText(s)) {
                    return s.trim();
                }
            } else {
                String s = v.asText();
                if (StringUtils.hasText(s)) {
                    return s.trim();
                }
            }
        }
        return null;
    }

    private List<DocumentPanelItem> limit(List<DocumentPanelItem> list) {
        return limit(list, Math.max(1, properties.getCaseTopK()));
    }

    private static List<DocumentPanelItem> limit(List<DocumentPanelItem> list, int top) {
        if (list.size() <= top) {
            return list;
        }
        return list.subList(0, top);
    }
}
