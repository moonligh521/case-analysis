package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P08/P10 的序号、计数和目录由数组派生，绝不采信模型自报 total/count。
 * 同时去除重复延展问题，避免“JSON 合法但成果空转”。
 */
@Component
public class ResultStructureCanonicalizer {

    public void canonicalize(CaseAnalysisResults results) {
        if (results == null) return;
        canonicalizeOpinion(results.getOpinion());
        canonicalizeExtend(results.getExtend());
        EvidenceCountNormalizer.normalize(results);
    }

    private void canonicalizeOpinion(CaseAnalysisResults.OpinionBlock opinion) {
        if (opinion == null) return;
        List<Map<String, Object>> rows = new ArrayList<>();
        int no = 1;
        for (Map<String, Object> source : safe(opinion.getSections())) {
            if (source == null) continue;
            Map<String, Object> row = new LinkedHashMap<>(source);
            removeDerived(row);
            String heading = text(row, "heading", "title", "h");
            String body = text(row, "body", "content");
            if (!StringUtils.hasText(heading) && !StringUtils.hasText(body)) continue;
            if (!row.containsKey("conclusionType") || !StringUtils.hasText(String.valueOf(row.get("conclusionType")))) {
                row.put("conclusionType", "UNDETERMINED");
            }
            if (!(row.get("partyArguments") instanceof Map)) {
                row.put("partyArguments", new LinkedHashMap<String, String>());
            }
            if (!(row.get("conditions") instanceof List)) {
                row.put("conditions", new ArrayList<>());
            }
            row.put("sectionNo", no++);
            rows.add(row);
        }
        opinion.setSections(rows);
    }

    private void canonicalizeExtend(CaseAnalysisResults.ExtendBlock extend) {
        if (extend == null) return;
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<String> seenQuestions = new LinkedHashSet<>();
        int no = 1;
        for (Map<String, Object> source : safe(extend.getItems())) {
            if (source == null) continue;
            Map<String, Object> row = new LinkedHashMap<>(source);
            removeDerived(row);
            String question = text(row, "question");
            String answer = text(row, "answer");
            String focus = text(row, "issueId");
            if (!StringUtils.hasText(focus)) {
                focus = text(row, "focusId", "phaseId", "disputeId");
            }
            String key = focus + "|" + question.replaceAll("[\\s：:？?，,。.]", "");
            if (!StringUtils.hasText(question) || !StringUtils.hasText(answer) || !seenQuestions.add(key)) continue;
            if (!StringUtils.hasText(text(row, "action"))) {
                row.put("action", "待进一步核实，完成前不新增或改变任何实体结论");
            }
            row.put("itemNo", no++);
            rows.add(row);
        }
        extend.setItems(rows);
        extend.setQuestions(rows.stream().map(row -> text(row, "question")).toList());
    }

    private static void removeDerived(Map<String, Object> row) {
        for (String key : List.of("count", "total", "totalCount", "sectionCount", "itemCount", "index", "number", "sectionNo", "itemNo")) {
            row.remove(key);
        }
    }

    private static List<Map<String, Object>> safe(List<Map<String, Object>> rows) {
        return rows == null ? List.of() : rows;
    }

    private static String text(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            Object value = row.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) return String.valueOf(value).trim();
        }
        return "";
    }
}
