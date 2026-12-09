package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import java.util.Map;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 将五成果拼成可导出 Word 的纯文本（文件名由调用方定为「法律意见分析.docx」）。
 */
public final class CaseAnalysisReportRenderer {

    private CaseAnalysisReportRenderer() {
    }

    public static String render(
            String title,
            CaseOrganizeSnapshot organize,
            List<CaseDisputeItem> disputes,
            CaseAnalysisResults results) {
        StringBuilder sb = new StringBuilder();
        sb.append("法律意见分析\n");
        if (StringUtils.hasText(title)) {
            sb.append(title.trim()).append('\n');
        }
        sb.append('\n');
        appendOrganize(sb, organize);
        appendDisputes(sb, disputes);
        appendJudgment(sb, results == null ? null : results.getJudgment());
        appendLawApply(sb, results == null ? null : results.getLawApply());
        appendOpinion(sb, results == null ? null : results.getOpinion());
        appendEvidence(sb, results == null ? null : results.getEvidence());
        appendExtend(sb, results == null ? null : results.getExtend());
        return sb.toString();
    }

    private static void appendOrganize(StringBuilder sb, CaseOrganizeSnapshot organize) {
        sb.append("案情梳理\n");
        if (organize == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        line(sb, "案由", organize.getCauseOfAction());
        line(sb, "原告", join(organize.getPlaintiffs()));
        line(sb, "被告", join(organize.getDefendants()));
        line(sb, "事实", join(organize.getFacts()));
        line(sb, "诉请", join(organize.getClaims()));
        sb.append('\n');
    }

    private static void appendDisputes(StringBuilder sb, List<CaseDisputeItem> disputes) {
        sb.append("争议焦点\n");
        if (CollectionUtils.isEmpty(disputes)) {
            sb.append("暂无数据\n\n");
            return;
        }
        int i = 1;
        for (CaseDisputeItem d : disputes) {
            if (d == null) {
                continue;
            }
            sb.append(i++).append(". ").append(nz(d.getTitle())).append('\n');
            if (StringUtils.hasText(d.getElaboration())) {
                sb.append(d.getElaboration().trim()).append('\n');
            }
        }
        sb.append('\n');
    }

    private static void appendJudgment(StringBuilder sb, CaseAnalysisResults.JudgmentBlock block) {
        sb.append("裁判预测\n");
        if (block == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        if (StringUtils.hasText(block.getNote())) {
            sb.append(block.getNote().trim()).append('\n');
        }
        appendStringList(sb, "支持因素", block.getSupportingFactors());
        appendStringList(sb, "不利因素", block.getUnfavorableFactors());
        if (!CollectionUtils.isEmpty(block.getSimilarCases())) {
            sb.append("类案\n");
            for (Map<String, Object> c : block.getSimilarCases()) {
                sb.append("- ").append(mapText(c, "title", "caseNo", "court", "result")).append('\n');
            }
        }
        sb.append('\n');
    }

    private static void appendLawApply(StringBuilder sb, CaseAnalysisResults.LawApplyBlock block) {
        sb.append("法律适用\n");
        if (block == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        if (StringUtils.hasText(block.getEmptyHint())
                && CollectionUtils.isEmpty(block.getStatutes())
                && CollectionUtils.isEmpty(block.getCases())) {
            sb.append(block.getEmptyHint().trim()).append("\n\n");
            return;
        }
        if (!CollectionUtils.isEmpty(block.getStatutes())) {
            sb.append("法规\n");
            for (Map<String, Object> s : block.getStatutes()) {
                sb.append("- ").append(mapText(s, "name", "articleNo", "article", "effectiveness")).append('\n');
            }
        }
        if (!CollectionUtils.isEmpty(block.getCases())) {
            sb.append("案例\n");
            for (Map<String, Object> c : block.getCases()) {
                sb.append("- ").append(mapText(c, "title", "caseNo")).append('\n');
            }
        }
        sb.append('\n');
    }

    private static void appendOpinion(StringBuilder sb, CaseAnalysisResults.OpinionBlock block) {
        sb.append("法律意见\n");
        if (block == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        if (StringUtils.hasText(block.getTitle())) {
            sb.append(block.getTitle().trim()).append('\n');
        }
        if (!CollectionUtils.isEmpty(block.getSections())) {
            for (Map<String, Object> sec : block.getSections()) {
                if (sec == null) {
                    continue;
                }
                String h = firstText(sec, "h", "heading");
                String body = firstText(sec, "body", "content");
                if (StringUtils.hasText(h)) {
                    sb.append(h).append('\n');
                }
                if (StringUtils.hasText(body)) {
                    sb.append(body).append('\n');
                }
            }
        }
        sb.append('\n');
    }

    private static void appendEvidence(StringBuilder sb, CaseAnalysisResults.EvidenceBlock block) {
        sb.append("证据清单\n");
        if (block == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        appendEvidenceList(sb, "已有证据", block.getExisting());
        appendEvidenceList(sb, "待收集", block.getToCollect());
        sb.append('\n');
    }

    private static void appendExtend(StringBuilder sb, CaseAnalysisResults.ExtendBlock block) {
        sb.append("延展分析\n");
        if (block == null) {
            sb.append("暂无数据\n\n");
            return;
        }
        if (!CollectionUtils.isEmpty(block.getItems())) {
            int i = 1;
            for (Map<String, Object> item : block.getItems()) {
                if (item == null) {
                    continue;
                }
                String q = firstText(item, "question");
                String a = firstText(item, "answer");
                sb.append(i++).append(". ").append(nz(q)).append('\n');
                if (StringUtils.hasText(a)) {
                    sb.append(a).append('\n');
                }
            }
        } else if (!CollectionUtils.isEmpty(block.getQuestions())) {
            int i = 1;
            for (String q : block.getQuestions()) {
                sb.append(i++).append(". ").append(nz(q)).append('\n');
            }
        } else {
            sb.append("暂无数据\n");
        }
        sb.append('\n');
    }

    private static void appendEvidenceList(StringBuilder sb, String label, List<Map<String, Object>> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        sb.append(label).append('\n');
        for (Map<String, Object> e : list) {
            sb.append("- ").append(mapText(e, "name", "purpose")).append('\n');
        }
    }

    private static void appendStringList(StringBuilder sb, String label, List<String> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        sb.append(label).append('：').append(String.join("；", list)).append('\n');
    }

    private static void line(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        sb.append(label).append('：').append(value.trim()).append('\n');
    }

    private static String join(List<String> list) {
        if (CollectionUtils.isEmpty(list)) {
            return null;
        }
        return String.join("、", list);
    }

    private static String mapText(Map<String, Object> m, String... keys) {
        if (m == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            Object v = m.get(k);
            if (v == null) {
                continue;
            }
            String t = String.valueOf(v).trim();
            if (t.isEmpty() || "null".equals(t)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(t);
        }
        return sb.toString();
    }

    private static String firstText(Map<String, Object> m, String... keys) {
        if (m == null) {
            return "";
        }
        for (String k : keys) {
            Object v = m.get(k);
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                return String.valueOf(v).trim();
            }
        }
        return "";
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
