package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/** P10 空壳时的确定性降级：基于争点与付款期次生成延展问题，不伪造结论。 */
@Component
public class ExtendFallback {

    public boolean applyIfShell(CaseAnalysisResults results, CaseOrganizeSnapshot organize, List<CaseDisputeItem> disputes) {
        if (results == null || !isExtendShell(results.getExtend())) {
            return false;
        }
        if (organize == null) {
            return false;
        }
        CaseAnalysisResults.ExtendBlock extend = results.getExtend();
        if (extend == null) {
            extend = new CaseAnalysisResults.ExtendBlock();
            results.setExtend(extend);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (CaseDisputeItem dispute : disputes == null ? List.<CaseDisputeItem>of() : disputes) {
            if (dispute == null || !StringUtils.hasText(dispute.getTitle())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("question", "待核实：" + dispute.getTitle());
            item.put("answer", answerFor(dispute.getTitle()));
            items.add(item);
            if (items.size() >= 3) {
                break;
            }
        }
        if (items.isEmpty()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("question", "各期付款触发条件是否已成就？");
            item.put("answer", "行动：逐期核对合同第3.1–3.4期条款、验收单、发票送达与项目方回款凭证；风险：未证明前不得推定全部欠款已到期，亦不应计算违约金起算日。");
            items.add(item);
        }
        extend.setItems(items);
        extend.setQuestions(items.stream().map(i -> String.valueOf(i.get("question"))).toList());
        return !isExtendShell(extend);
    }

    public static boolean isExtendShell(CaseAnalysisResults.ExtendBlock extend) {
        if (extend == null) {
            return true;
        }
        boolean hasItems = !CollectionUtils.isEmpty(extend.getItems());
        boolean hasQuestions = !CollectionUtils.isEmpty(extend.getQuestions());
        if (!hasItems && !hasQuestions) {
            return true;
        }
        if (hasItems) {
            for (Map<String, Object> item : extend.getItems()) {
                if (item == null) {
                    continue;
                }
                String q = str(item.get("question"));
                String a = str(item.get("answer"));
                if (q.length() >= 12 && a.length() >= 55
                        && (a.contains("行动") || a.contains("建议") || a.contains("核对"))
                        && (a.contains("风险") || a.contains("不得") || a.contains("影响"))) {
                    return false;
                }
            }
        }
        // questions-only is an empty deliverable; it must fall back to items with answers.
        return true;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String answerFor(String title) {
        String focus = StringUtils.hasText(title) ? title : "当前争点";
        return "当前已知：合同条款可证明付款条件存在，但验收、开票、项目方回款或质保条件的实际成就仍待材料核验。"
                + "行动：围绕“" + focus + "”调取对应期次的签收/验收文件、发票及送达凭证、项目方付款或结算凭证，并与已付款流水逐笔对账。"
                + "风险：未补足前只能作条件性主张，不得认定期款当然到期或直接计算违约金。";
    }
}
