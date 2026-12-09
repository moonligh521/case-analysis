package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 合同争点规则分类：只输出类型与置信度，不决定 query 文本。 */
@Component
public class LegalIssueClassifier {

    private static final Map<String, String[]> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put("PAYMENT_CONDITION", new String[] {"第三人付款", "背靠背", "付款条件", "项目方未付款", "价款请求"});
        KEYWORDS.put("DELIVERY_ACCEPTANCE", new String[] {"验收", "交付", "签收", "质量异议"});
        KEYWORDS.put("WARRANTY_RETAINAGE", new String[] {"质保", "尾款"});
        KEYWORDS.put("DEFAULT_INTEREST", new String[] {"违约金", "利息", "逾期付款"});
        KEYWORDS.put("CONTRACT_TERMINATION", new String[] {"解除", "终止", "恢复原状"});
    }

    public Classification classify(CaseDisputeItem dispute) {
        String text = textOf(dispute);
        List<String> matched = new ArrayList<>();
        int hits = 0;
        String primary = "GENERAL_CONTRACT";
        int primaryHits = 0;
        for (Map.Entry<String, String[]> e : KEYWORDS.entrySet()) {
            int typeHits = 0;
            for (String kw : e.getValue()) {
                if (text.contains(kw)) {
                    typeHits++;
                    hits++;
                }
            }
            if (typeHits > 0) {
                matched.add(e.getKey());
                if (typeHits > primaryHits) {
                    primaryHits = typeHits;
                    primary = e.getKey();
                }
            }
        }
        boolean mixed = matched.size() >= 2;
        double score;
        if (matched.isEmpty()) {
            score = 0.2;
        } else if (mixed) {
            score = Math.min(0.49, 0.2 + 0.1 * hits);
        } else {
            score = Math.min(1.0, 0.5 + 0.2 * primaryHits);
        }
        return new Classification(primary, List.copyOf(matched), score, mixed);
    }

    public static String textOf(CaseDisputeItem dispute) {
        if (dispute == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(dispute.getTitle())) {
            sb.append(dispute.getTitle());
        }
        if (StringUtils.hasText(dispute.getFactBasis())) {
            sb.append(' ').append(dispute.getFactBasis());
        }
        if (StringUtils.hasText(dispute.getElaboration())) {
            sb.append(' ').append(dispute.getElaboration());
        }
        return sb.toString();
    }

    public record Classification(String primaryType, List<String> matchedTypes, double score, boolean mixed) {}
}
