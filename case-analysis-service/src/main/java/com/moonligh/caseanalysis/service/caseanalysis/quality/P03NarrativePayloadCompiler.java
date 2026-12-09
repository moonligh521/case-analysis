package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P03 v2 叙述入参编译：压上下文、禁付款期复述、限制事实条数与单条长度，以缩短模型生成时延。
 * <p>付款期全文由账本落库，不得再塞进 narrative JSON 让模型抄写。
 */
@Component
@RequiredArgsConstructor
public class P03NarrativePayloadCompiler {

    private static final String PREFIX = "【P03_NARRATIVE】";
    private static final String SUPPLEMENT_PREFIX = "【P03_SUPPLEMENT】";
    /** 入参硬预算（含前缀）；过大只会拖慢首 token 与长输出。 */
    static final int INPUT_CHAR_BUDGET = 3_200;
    /** 单条事实说明上限；页码/来源保留，正文截断。 */
    static final int FACT_TEXT_LIMIT = 140;

    private final ObjectMapper objectMapper;
    private final P03Properties properties;

    public P03NarrativePayload compile(CaseSyncSnapshot sync, P03EvidenceLedger ledger) {
        List<EvidenceFact> ranked = selectFacts(sync, ledger.confirmedFacts());
        List<EvidenceFact> mandatoryRiskFacts = ranked.stream()
                .filter(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()))
                .toList();
        List<EvidenceFact> otherFacts = ranked.stream()
                .filter(f -> !("ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status())))
                .toList();
        List<EvidenceFact> mainFacts =
                fitFactsWithinBudget(sync, ledger, mandatoryRiskFacts, otherFacts, INPUT_CHAR_BUDGET, false);
        int overflowStart = mainFacts.size();
        boolean supplementRequired = ranked.size() > mainFacts.size()
                && needsSupplement(sync, ranked.subList(Math.min(overflowStart, ranked.size()), ranked.size()));

        String mainJson = serializeBody(sync, ledger, mainFacts, false);
        String payload = PREFIX + mainJson;
        String inputHash = P03EvidenceLedgerCompiler.sha256(mainJson);

        String supplementPayload = null;
        if (supplementRequired) {
            List<EvidenceFact> overflowCandidates = ranked.subList(
                    overflowStart,
                    Math.min(ranked.size(), overflowStart + properties.getMaxSupplementFacts()));
            List<EvidenceFact> supplementMandatory = overflowCandidates.stream()
                    .filter(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()))
                    .toList();
            List<EvidenceFact> supplementOther = overflowCandidates.stream()
                    .filter(f -> !("ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status())))
                    .toList();
            List<EvidenceFact> supplementFacts = fitFactsWithinBudget(
                    sync, ledger, supplementMandatory, supplementOther, INPUT_CHAR_BUDGET, true);
            if (!supplementFacts.isEmpty()) {
                supplementPayload = SUPPLEMENT_PREFIX + serializeBody(sync, ledger, supplementFacts, true);
            }
        }

        return new P03NarrativePayload(
                payload,
                inputHash,
                mainFacts.size(),
                supplementRequired && supplementPayload != null,
                supplementPayload);
    }

    /** 先装入 mandatory 风险事实，再按预算装入其余事实；单条风险超预算时截断说明文本。 */
    List<EvidenceFact> fitFactsWithinBudget(
            CaseSyncSnapshot sync,
            P03EvidenceLedger ledger,
            List<EvidenceFact> mandatoryRiskFacts,
            List<EvidenceFact> otherFacts,
            int charBudget,
            boolean supplement) {
        List<EvidenceFact> selected = new ArrayList<>();
        int maxFacts = supplement ? properties.getMaxSupplementFacts() : properties.getMaxNarrativeFacts();

        for (EvidenceFact risk : mandatoryRiskFacts) {
            EvidenceFact toAdd = clipFact(risk);
            List<EvidenceFact> trial = new ArrayList<>(selected);
            trial.add(toAdd);
            if (serializeBody(sync, ledger, trial, supplement).length() > charBudget) {
                toAdd = truncateRiskFact(toAdd);
                trial = new ArrayList<>(selected);
                trial.add(toAdd);
            }
            selected.add(toAdd);
        }

        for (EvidenceFact fact : otherFacts) {
            if (selected.size() >= maxFacts) {
                break;
            }
            EvidenceFact clipped = clipFact(fact);
            List<EvidenceFact> trial = new ArrayList<>(selected);
            trial.add(clipped);
            if (serializeBody(sync, ledger, trial, supplement).length() <= charBudget) {
                selected.add(clipped);
            } else {
                break;
            }
        }
        return selected;
    }

    private EvidenceFact truncateRiskFact(EvidenceFact risk) {
        String text = risk.text();
        if (text == null || text.length() <= 80) {
            return risk;
        }
        int marker = text.indexOf("该材料仅反映");
        if (marker > 0) {
            String head = text.substring(0, Math.min(marker + 40, text.length()));
            return new EvidenceFact(risk.type(), head, risk.materialName(), risk.sourceFactId(), risk.pageNo(), risk.status());
        }
        return new EvidenceFact(
                risk.type(),
                text.substring(0, 80) + "…",
                risk.materialName(),
                risk.sourceFactId(),
                risk.pageNo(),
                risk.status());
    }

    private static EvidenceFact clipFact(EvidenceFact fact) {
        if (fact == null || fact.text() == null || fact.text().length() <= FACT_TEXT_LIMIT) {
            return fact;
        }
        return new EvidenceFact(
                fact.type(),
                fact.text().substring(0, FACT_TEXT_LIMIT - 1) + "…",
                fact.materialName(),
                fact.sourceFactId(),
                fact.pageNo(),
                fact.status());
    }

    private List<EvidenceFact> selectFacts(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        List<EvidenceFact> ranked = new ArrayList<>(facts == null ? List.of() : facts);
        ranked.sort(Comparator.comparingInt(f -> priority(sync, f)));
        return ranked;
    }

    private int priority(CaseSyncSnapshot sync, EvidenceFact fact) {
        if ("RISK".equals(fact.status()) && "ACCEPTANCE".equals(fact.type())) {
            return 0;
        }
        if ("PERFORMANCE".equals(fact.type()) || "PAYMENT".equals(fact.type())) {
            return 4;
        }
        if ("CONTRACT".equals(fact.type())) {
            return 2;
        }
        if (StringUtils.hasText(sync.getSummary()) && fact.text() != null
                && sync.getSummary().contains(fact.text().substring(0, Math.min(8, fact.text().length())))) {
            return 1;
        }
        return 5;
    }

    private boolean needsSupplement(CaseSyncSnapshot sync, List<EvidenceFact> overflow) {
        if (!StringUtils.hasText(sync.getAnalysisFocus())) {
            return overflow.size() > properties.getMaxSupplementFacts();
        }
        String focus = sync.getAnalysisFocus();
        return overflow.stream().anyMatch(f -> f.text() != null
                && f.text().contains(focus.substring(0, Math.min(4, focus.length()))));
    }

    String serializeBody(CaseSyncSnapshot sync, P03EvidenceLedger ledger, List<EvidenceFact> facts, boolean supplement) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            Map<String, Object> userInput = new LinkedHashMap<>();
            userInput.put("summary", clip(sync.getSummary(), 480));
            if (StringUtils.hasText(sync.getAnalysisFocus())) {
                userInput.put("analysisFocus", clip(sync.getAnalysisFocus(), 120));
            }
            if (StringUtils.hasText(sync.getCourt())) {
                userInput.put("court", sync.getCourt());
            }
            if (StringUtils.hasText(sync.getJudge())) {
                userInput.put("judge", sync.getJudge());
            }
            body.put("userInput", userInput);
            body.put("facts", facts.stream().map(this::toMap).toList());
            // 风险只给 id，避免与 facts 双份正文
            List<String> riskIds = facts.stream()
                    .filter(f -> "RISK".equals(f.status()) && StringUtils.hasText(f.sourceFactId()))
                    .map(EvidenceFact::sourceFactId)
                    .distinct()
                    .toList();
            if (!riskIds.isEmpty()) {
                body.put("riskFactIds", riskIds);
            }
            body.put("deterministicPendingTopics", deterministicPendingTopics(ledger));
            body.put("paymentPlanProvidedBySystem", ledger.hasPaymentPlan());
            body.put("outputContract", outputContract(supplement, ledger.hasPaymentPlan()));
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException("P03 narrative payload 编译失败", e);
        }
    }

    private Map<String, Object> toMap(EvidenceFact fact) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", fact.type());
        m.put("text", fact.text());
        m.put("sourceFactId", fact.sourceFactId());
        if (fact.pageNo() != null) {
            m.put("pageNo", fact.pageNo());
        }
        if (StringUtils.hasText(fact.materialName())) {
            m.put("materialName", fact.materialName());
        }
        m.put("status", fact.status());
        return m;
    }

    private static Map<String, String> outputContract(boolean supplement, boolean paymentPlanProvided) {
        Map<String, String> c = new LinkedHashMap<>();
        if (supplement) {
            c.put("scope", "facts_and_pendingChecks_only");
            c.put("forbidden", "parties,causeOfAction,claims,paymentPhases");
        } else {
            c.put("scope", "narrative_only");
            c.put("required", "plaintiffs,defendants,causeOfActionCandidate,facts,claims,pendingChecks");
            c.put("forbidden", "paymentPhases");
        }
        c.put(
                "brevity",
                "facts≤12条且每条≤80字；pendingChecks≤2条且不重复 deterministicPendingTopics；"
                        + "禁止抄写付款条件原文/大写金额。"
                        + (paymentPlanProvided
                                ? "付款期已由系统账本落库，输出中禁止 paymentPhases 与长条件复述。"
                                : ""));
        return c;
    }

    private static List<String> deterministicPendingTopics(P03EvidenceLedger ledger) {
        LinkedHashSet<String> topics = new LinkedHashSet<>();
        if (ledger == null || ledger.deterministicPendingCheckItems() == null) {
            return List.of();
        }
        for (var item : ledger.deterministicPendingCheckItems()) {
            if (item == null || item.getCheckId() == null) {
                continue;
            }
            switch (item.getCheckId()) {
                case PendingCheckIds.PROJECT_PAYMENT_97 -> topics.add("项目方97%回款");
                case PendingCheckIds.FINAL_ACCEPTANCE_REPORT -> topics.add("本合同终验");
                case PendingCheckIds.RECTIFICATION_AND_QUALITY -> topics.add("整改/质量异议/质保");
                case PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION -> topics.add("总包/关联验收材料关联性");
                case PendingCheckIds.INVOICE_AND_DELIVERY -> topics.add("发票开具及送达");
                case PendingCheckIds.PAID_AMOUNT_FLOW -> topics.add("已付款流水及核销");
                default -> {
                    if (StringUtils.hasText(item.getSemanticTopic())) {
                        topics.add(item.getSemanticTopic());
                    } else if (StringUtils.hasText(item.getMessage())) {
                        topics.add(clip(item.getMessage(), 40));
                    }
                }
            }
        }
        return new ArrayList<>(topics);
    }

    private static String clip(String raw, int max) {
        if (!StringUtils.hasText(raw) || raw.length() <= max) {
            return raw == null ? "" : raw;
        }
        return raw.substring(0, max - 1) + "…";
    }
}
