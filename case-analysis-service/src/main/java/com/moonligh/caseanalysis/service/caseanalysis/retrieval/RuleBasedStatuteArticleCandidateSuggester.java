package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 无 MCP 条号时的规则候选：常见合同/买卖争点优先尝试民法典与买卖合同司法解释核心条文。
 */
@Component
public class RuleBasedStatuteArticleCandidateSuggester {

    public List<StatuteArticleCandidateSuggester.Candidate> suggest(String lawName, String issueQuery, String issueTitle) {
        String blob = ((lawName == null ? "" : lawName) + " " + (issueQuery == null ? "" : issueQuery) + " "
                + (issueTitle == null ? "" : issueTitle)).toLowerCase(Locale.ROOT);
        List<StatuteArticleCandidateSuggester.Candidate> out = new ArrayList<>();
        if (blob.contains("买卖合同") || blob.contains("民法典")) {
            add(out, "中华人民共和国民法典", "第577条");
            add(out, "中华人民共和国民法典", "第626条");
            add(out, "中华人民共和国民法典", "第628条");
        }
        if (blob.contains("买卖合同") || blob.contains("价款") || blob.contains("支付") || blob.contains("付款")) {
            add(out, "最高人民法院关于审理买卖合同纠纷案件适用法律问题的解释", "第1条");
            add(out, "最高人民法院关于审理买卖合同纠纷案件适用法律问题的解释", "第8条");
            add(out, "最高人民法院关于审理买卖合同纠纷案件适用法律问题的解释", "第24条");
        }
        if (blob.contains("第三人") || blob.contains("项目方") || blob.contains("付款前提") || blob.contains("背靠背")) {
            add(out, "最高人民法院关于大型企业与中小企业约定以第三方支付款项为付款前提条款效力问题的批复", "第1条");
        }
        if (StringUtils.hasText(lawName)) {
            for (String article : defaultArticlesForLaw(lawName)) {
                add(out, lawName, article);
            }
        }
        return out;
    }

    private static List<String> defaultArticlesForLaw(String lawName) {
        String n = lawName.toLowerCase(Locale.ROOT);
        if (n.contains("买卖合同") && n.contains("解释")) {
            return List.of("第1条", "第8条", "第24条");
        }
        if (n.contains("民法典")) {
            return List.of("第577条", "第626条");
        }
        if (n.contains("第三方支付") || n.contains("付款前提")) {
            return List.of("第1条");
        }
        return List.of();
    }

    private static void add(List<StatuteArticleCandidateSuggester.Candidate> out, String lawName, String articleNo) {
        if (!StringUtils.hasText(articleNo)) return;
        for (StatuteArticleCandidateSuggester.Candidate existing : out) {
            if (lawName.equals(existing.lawName()) && articleNo.equals(existing.articleNo())) return;
        }
        out.add(new StatuteArticleCandidateSuggester.Candidate(lawName, articleNo));
    }
}
