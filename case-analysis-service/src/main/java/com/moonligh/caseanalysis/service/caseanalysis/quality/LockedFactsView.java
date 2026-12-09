package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 成果阶段共享口径：材料记载 vs AI 推断，供 P06–P10 同一注入，避免跨 Tab 打架。
 */
public final class LockedFactsView {

    /** 期次比例写法，如「30%」「37 ％」 */
    private static final Pattern PERCENT = Pattern.compile("[0-9]{1,3}\\s*[%％]");

    private final List<String> recorded;
    private final List<String> assertions;
    private final List<String> inferred;
    private final List<String> rules;

    private LockedFactsView(List<String> recorded, List<String> assertions, List<String> inferred, List<String> rules) {
        this.recorded = List.copyOf(recorded);
        this.assertions = List.copyOf(assertions);
        this.inferred = List.copyOf(inferred);
        this.rules = List.copyOf(rules);
    }

    public List<String> recorded() {
        return recorded;
    }

    public List<String> inferred() {
        return inferred;
    }

    /** 当事人单方陈述或主张；不得在成果中升级表述为已查明/双方确认。 */
    public List<String> assertions() {
        return assertions;
    }

    public List<String> rules() {
        return rules;
    }

    public Map<String, Object> toPayloadMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recorded", recorded);
        m.put("assertions", assertions);
        m.put("inferred", inferred);
        m.put("rules", rules);
        return m;
    }

    /** 注入 Agent 的硬约束短文 */
    public String rulesBlock() {
        if (rules.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("【口径硬约束·全成果共用】\n");
        for (int i = 0; i < rules.size(); i++) {
            sb.append(i + 1).append(". ").append(rules.get(i)).append('\n');
        }
        return sb.toString().trim();
    }

    public static LockedFactsView from(CaseOrganizeSnapshot org) {
        List<String> facts = org == null || org.getFacts() == null ? List.of() : org.getFacts();
        List<String> pending =
                org == null || org.getPendingChecks() == null ? List.of() : org.getPendingChecks();
        String joined = String.join(" ", facts).toLowerCase(Locale.ROOT);
        String pendingJoined = String.join(" ", pending).toLowerCase(Locale.ROOT);

        List<String> recorded = new ArrayList<>();
        List<String> assertions = new ArrayList<>();
        List<String> inferred = new ArrayList<>();
        List<String> rules = new ArrayList<>();

        for (String fact : facts) {
            if (!StringUtils.hasText(fact)) {
                continue;
            }
            if (fact.startsWith("[用户陈述]")) {
                assertions.add(fact);
            } else if (fact.startsWith("[材料:") || fact.startsWith("[文件]")) {
                recorded.add(fact);
            }
        }
        if (!assertions.isEmpty()) {
            rules.add("【当事人主张】字段仅表示用户单方陈述；不得写成锁定事实、已查明事实、双方确认或法院认定。");
        }

        boolean hasFourPhases = containsAny(joined, "分四期", "四期付款", "四期支付");
        // 期次明细的常见写法是「30%预付款、37%终验款」这类比例+款项名，而非「一期/二期」序数
        boolean hasPhaseDetail = containsAny(
                        joined,
                        "一期",
                        "二期",
                        "三期",
                        "首期",
                        "尾款比例",
                        "支付至",
                        "预付款",
                        "首付款",
                        "进度款",
                        "终验款",
                        "尾款",
                        "质保金",
                        "到货款",
                        "验收款")
                || PERCENT.matcher(joined).find();
        if (hasFourPhases && !hasPhaseDetail) {
            recorded.add("材料称合同分四期付款，事实中未列明各期比例与触发条件");
            rules.add("涉及分四期付款时，未列明的期次写为「该期触发条件待核原件」，禁止写成已查明各期条件。");
        } else if (hasFourPhases) {
            recorded.add("材料记载分四期付款及部分期次比例");
        }

        boolean deliveryAccept = containsAny(joined, "到货验收");
        boolean completionAccept = containsAny(joined, "竣工验收");
        boolean warrantyEnd = containsAny(joined, "质保期届满", "质保期满", "质保期结束");
        if (warrantyEnd && deliveryAccept && !completionAccept) {
            inferred.add("若以到货验收日作为质保起算，则质保期可能已届满（附条件推断）");
            rules.add("质保期届满若仅由到货验收反推，必须标注为「附条件AI推断」，禁止写成「材料直接记载质保期已届满」。");
        } else if (warrantyEnd) {
            recorded.add("材料记载质保期届满相关表述");
            rules.add("引用质保期届满时区分材料记载与推断；无竣工验收依据时不得写成已查明届满。");
        }

        if (containsAny(joined + " " + pendingJoined, "项目方未", "未支付", "背对背", "业主未付")) {
            recorded.add("材料出现项目方/上游未付款或类似拒付事由记载");
            rules.add("「项目方未支付」等属抗辩线索，阐述中标记为可能抗辩，不得写成法院已认定事实。");
        }

        if (recorded.isEmpty() && !facts.isEmpty() && assertions.isEmpty()) {
            recorded.add("以已梳理的事实与待核事项为准，禁止跨成果编造冲突口径");
        }
        if (rules.isEmpty()) {
            rules.add("材料记载与AI推断必须区分；冲突与待核不得写成已查明。");
        }
        return new LockedFactsView(recorded, assertions, inferred, rules);
    }

    private static boolean containsAny(String text, String... keys) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String k : keys) {
            if (text.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
