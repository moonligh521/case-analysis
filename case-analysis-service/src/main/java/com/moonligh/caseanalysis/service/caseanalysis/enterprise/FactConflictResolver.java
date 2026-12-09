package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.service.caseanalysis.quality.GraphPendingCheckSupport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckFactory;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckMetrics;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 可审计的冲突裁决：仅对白名单相斥字段、同范围、双锚点事实生成冲突待核。
 */
@Component
public class FactConflictResolver {

    private final ConflictComparator comparator;

    public FactConflictResolver() {
        this(new ConflictComparator());
    }

    public FactConflictResolver(ConflictComparator comparator) {
        this.comparator = comparator == null ? new ConflictComparator() : comparator;
    }

    public void resolve(CaseKnowledgeGraph graph) {
        if (graph == null || graph.getFacts() == null) {
            return;
        }
        Map<String, List<ConflictComparableFact>> byGroup = new LinkedHashMap<>();
        for (EvidenceFact candidate : graph.getFacts()) {
            ConflictComparableFact view = toComparable(candidate);
            if (view == null) {
                continue;
            }
            String groupKey = view.factField() + "|"
                    + nullToEmpty(view.contractKey()) + "|"
                    + nullToEmpty(view.partyKey()) + "|"
                    + nullToEmpty(view.subjectKey()) + "|"
                    + nullToEmpty(view.temporalScope());
            byGroup.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(view);
        }
        for (List<ConflictComparableFact> group : byGroup.values()) {
            for (int i = 0; i < group.size(); i++) {
                for (int j = i + 1; j < group.size(); j++) {
                    ConflictComparableFact left = group.get(i);
                    ConflictComparableFact right = group.get(j);
                    Optional<ConflictComparator.ConflictDecision> decision = comparator.compare(left, right);
                    if (decision.isEmpty()) {
                        continue;
                    }
                    int leftPri = priority(left.source().getSourceType());
                    int rightPri = priority(right.source().getSourceType());
                    if (leftPri == rightPri) {
                        markConflict(graph, left, right, decision.get());
                    } else if (rightPri > leftPri) {
                        markSuperseded(left.source(), right.source(), "MATERIAL_WINS");
                    } else {
                        markSuperseded(right.source(), left.source(), "MATERIAL_WINS");
                    }
                }
            }
        }
    }

    ConflictComparableFact toComparable(EvidenceFact fact) {
        if (fact == null || fact.getValue() == null || fact.isSuperseded()) {
            return null;
        }
        String factField = mapFactField(fact);
        if (factField == null) {
            return null;
        }
        EvidenceAnchor anchor = toAnchor(fact);
        if (anchor == null) {
            PendingCheckMetrics.recordConflictRejected("missing_anchor");
            return null;
        }
        String raw = String.valueOf(fact.getValue());
        return new ConflictComparableFact(
                extractContractKey(raw),
                extractPartyKey(raw, fact),
                extractSubjectKey(raw),
                factField,
                normalizeRaw(raw),
                extractTemporalScope(raw),
                anchor,
                fact);
    }

    private static String mapFactField(EvidenceFact fact) {
        String type = fact.getType() == null ? "" : fact.getType().toUpperCase(Locale.ROOT);
        String raw = String.valueOf(fact.getValue()).toLowerCase(Locale.ROOT);
        if ("PARTY".equals(type) || type.contains("PARTY") || raw.contains("统一社会信用代码")) {
            return "CONTRACT_PARTY";
        }
        if (type.contains("PRICE") || raw.contains("合同总价") || raw.contains("合同金额")) {
            return "CONTRACT_AMOUNT";
        }
        boolean amountLike = raw.contains("金额") || raw.contains("元") || raw.contains("万元") || raw.contains("万");
        boolean paidAmount = amountLike && (raw.contains("已付") || raw.contains("付款金额") || raw.contains("支付金额"));
        if (paidAmount || (type.contains("PAYMENT") && paidAmount)) {
            return "PAYMENT_AMOUNT";
        }
        if (raw.contains("已支付") || raw.contains("未支付") || raw.contains("已付款") || raw.contains("未付款")
                || raw.contains("付款状态")) {
            return "PAYMENT_STATUS";
        }
        if (type.contains("ACCEPTANCE") || raw.contains("终验") || raw.contains("验收合格")
                || raw.contains("未验收") || raw.contains("整改") || raw.contains("到货验收") || raw.contains("初验")) {
            return "ACCEPTANCE_STATUS";
        }
        if (raw.contains("签订日期") || raw.contains("签署日期") || (raw.contains("签订") && raw.contains("日"))) {
            return "CONTRACT_DATE";
        }
        // 付款条款叙述本身不是金额冲突字段
        if (type.contains("PAYMENT") || type.contains("AMOUNT")) {
            return null;
        }
        return null;
    }

    private static EvidenceAnchor toAnchor(EvidenceFact fact) {
        if (!StringUtils.hasText(fact.getSourceLocator()) && !StringUtils.hasText(fact.getQuote())
                && fact.getValue() == null) {
            return null;
        }
        EvidenceAnchor anchor = new EvidenceAnchor();
        anchor.setFactId(fact.getId());
        String locator = fact.getSourceLocator();
        if (!StringUtils.hasText(locator)) {
            // 冲突必须有材料定位；仅有 factId 不足以进入用户冲突卡
            return null;
        }
        int pageIdx = locator.toLowerCase(Locale.ROOT).indexOf("p.");
        if (pageIdx >= 0) {
            String name = locator.substring(0, pageIdx).replaceAll("[·•\\s]+$", "").trim();
            if (StringUtils.hasText(name)) {
                anchor.setFileName(name);
            }
            String pagePart = locator.substring(pageIdx + 2).replaceAll("[^0-9].*$", "");
            if (!pagePart.isEmpty()) {
                try {
                    int page = Integer.parseInt(pagePart);
                    anchor.setPageFrom(page);
                    anchor.setPageTo(page);
                } catch (NumberFormatException ignored) {
                    // keep filename
                }
            }
        } else {
            anchor.setFileName(locator);
        }
        String quote = StringUtils.hasText(fact.getQuote()) ? fact.getQuote() : String.valueOf(fact.getValue());
        anchor.setQuote(quote);
        if (!StringUtils.hasText(anchor.getFileName()) || !StringUtils.hasText(anchor.getQuote())) {
            return null;
        }
        return anchor;
    }

    private static void markSuperseded(EvidenceFact loser, EvidenceFact winner, String resolution) {
        loser.setSuperseded(true);
        loser.setResolution(resolution);
        loser.getConflictsWith().add(winner.getId());
    }

    private static void markConflict(
            CaseKnowledgeGraph graph,
            ConflictComparableFact left,
            ConflictComparableFact right,
            ConflictComparator.ConflictDecision decision) {
        EvidenceFact a = left.source();
        EvidenceFact b = right.source();
        a.setStatus(KnowledgeStatus.CONFLICTED);
        b.setStatus(KnowledgeStatus.CONFLICTED);
        a.setResolution("HUMAN_CONFIRMATION_REQUIRED");
        b.setResolution("HUMAN_CONFIRMATION_REQUIRED");
        a.getConflictsWith().add(b.getId());
        b.getConflictsWith().add(a.getId());
        PendingCheck item = PendingCheckFactory.factConflict(
                a, b, left.anchor(), right.anchor(), decision.conflictField(), decision.leftValue(), decision.rightValue());
        if (item == null) {
            PendingCheckMetrics.recordConflictRejected("factory_rejected");
            return;
        }
        GraphPendingCheckSupport.add(graph, item);
        PendingCheckMetrics.recordConflictCreated(decision.conflictField());
        graph.setHumanConfirmationRequired(true);
    }

    private static int priority(String source) {
        if (source == null) {
            return 10;
        }
        if (source.contains("MATERIAL")) {
            return 100;
        }
        if (source.contains("USER")) {
            return 70;
        }
        if (source.contains("ORGANIZE")) {
            return 40;
        }
        return 10;
    }

    private static String extractContractKey(String raw) {
        if (raw == null) {
            return "";
        }
        int idx = raw.indexOf("合同编号");
        if (idx >= 0) {
            return raw.substring(idx, Math.min(raw.length(), idx + 24)).replaceAll("\\s+", "");
        }
        return "DEFAULT_CONTRACT";
    }

    private static String extractPartyKey(String raw, EvidenceFact fact) {
        if (fact.getType() != null && fact.getType().toUpperCase(Locale.ROOT).contains("PARTY")) {
            return normalizeRaw(raw);
        }
        return "";
    }

    private static String extractTemporalScope(String raw) {
        if (raw == null) {
            return "";
        }
        int phase = raw.indexOf("phase=");
        if (phase < 0) {
            return "";
        }
        int end = phase + "phase=".length();
        while (end < raw.length()) {
            char c = raw.charAt(end);
            if (Character.isWhitespace(c) || c == ',' || c == ';' || c == '，' || c == '；') {
                break;
            }
            end++;
        }
        return raw.substring(phase, end);
    }

    private static String extractSubjectKey(String raw) {
        return extractTemporalScope(raw);
    }

    private static String normalizeRaw(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}
