package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P04 争点候选工厂（设计名）。规则先产出 IssueCandidate；模型仅合并措辞。
 * <p>可与既有 DeterministicDisputeCandidateFactory 并行：DisputeStage 根治路径先跑画像工厂，
 * 再用本工厂 attachFactIds；本类不直接依赖画像/法源快照包，避免耦合未提交 WIP。
 */
@Component
public class ContractIssueCandidateFactory {

    /** 设计契约：单条候选构建。 */
    public IssueCandidate build(
            String issueCode,
            List<String> factIds,
            List<String> paymentPhaseNos,
            int priority,
            List<String> openConditions) {
        String code = issueCode == null ? "" : issueCode.trim();
        if (!ContractDomainIssueCode.isKnown(code)) {
            throw new IllegalArgumentException("unknown contract issueCode: " + issueCode);
        }
        List<String> facts = sanitizeIds(factIds);
        if (facts.isEmpty()) {
            throw new IllegalArgumentException("IssueCandidate requires at least one factId: " + code);
        }
        return new IssueCandidate(code, facts, sanitizeIds(paymentPhaseNos), priority, sanitizeIds(openConditions));
    }

    /**
     * 由 P03 归一化事实与付款期次规则生成候选（工厂优先于模型）。
     * 仅绑定已存在的 FactBullet.id / phase 标识，不发明来源。
     */
    public List<IssueCandidate> create(NormalizedOrganize normalized, CaseOrganizeSnapshot organize) {
        Map<ContractDomainIssueCode, LinkedHashSet<String>> factMap = new LinkedHashMap<>();
        Map<ContractDomainIssueCode, LinkedHashSet<String>> phaseMap = new LinkedHashMap<>();
        Map<ContractDomainIssueCode, LinkedHashSet<String>> openMap = new LinkedHashMap<>();

        List<FactBullet> bullets =
                normalized == null || normalized.getFactBullets() == null
                        ? List.of()
                        : normalized.getFactBullets();
        for (FactBullet bullet : bullets) {
            if (bullet == null || !StringUtils.hasText(bullet.getId())) {
                continue;
            }
            String factId = bullet.getId().trim();
            String haystack = join(bullet.getText(), String.join(" ", bullet.getTags() == null ? List.of() : bullet.getTags()));
            for (ContractDomainIssueCode code : matchCodes(haystack)) {
                factMap.computeIfAbsent(code, k -> new LinkedHashSet<>()).add(factId);
            }
        }

        List<ContractPaymentPhase> phases =
                organize == null || organize.getPaymentPhases() == null
                        ? List.of()
                        : organize.getPaymentPhases();
        for (ContractPaymentPhase phase : phases) {
            if (phase == null) {
                continue;
            }
            String phaseNo = StringUtils.hasText(phase.getPhase()) ? phase.getPhase().trim() : null;
            LinkedHashSet<String> paymentFacts = factMap.computeIfAbsent(
                    ContractDomainIssueCode.PAYMENT_DUE, k -> new LinkedHashSet<>());
            if (phase.getEvidenceFactIds() != null) {
                for (String id : phase.getEvidenceFactIds()) {
                    if (StringUtils.hasText(id)) {
                        paymentFacts.add(id.trim());
                    }
                }
            }
            if (phase.getClauseSourceIds() != null) {
                for (String id : phase.getClauseSourceIds()) {
                    if (StringUtils.hasText(id)) {
                        paymentFacts.add(id.trim());
                    }
                }
            }
            if (phaseNo != null) {
                phaseMap.computeIfAbsent(ContractDomainIssueCode.PAYMENT_DUE, k -> new LinkedHashSet<>())
                        .add(phaseNo);
            }
            if (phase.getMissingEvidenceTypes() != null) {
                for (String missing : phase.getMissingEvidenceTypes()) {
                    if (StringUtils.hasText(missing)) {
                        openMap.computeIfAbsent(ContractDomainIssueCode.PAYMENT_DUE, k -> new LinkedHashSet<>())
                                .add(missing.trim());
                    }
                }
            }
        }

        if (organize != null) {
            boolean hasParty = (organize.getPlaintiffs() != null && !organize.getPlaintiffs().isEmpty())
                    || (organize.getDefendants() != null && !organize.getDefendants().isEmpty());
            if (hasParty) {
                LinkedHashSet<String> partyFacts =
                        factMap.computeIfAbsent(ContractDomainIssueCode.CONTRACT_PARTY, k -> new LinkedHashSet<>());
                // 主体争点至少锚定一条已存在事实；若无事实则用合成锚点前缀标记待核（仍不引用模型发明 id）
                if (partyFacts.isEmpty() && !bullets.isEmpty()) {
                    for (FactBullet b : bullets) {
                        if (b != null && StringUtils.hasText(b.getId())) {
                            partyFacts.add(b.getId().trim());
                            break;
                        }
                    }
                }
            }
            if (organize.getPendingCheckItems() != null) {
                for (PendingCheck check : organize.getPendingCheckItems()) {
                    if (check == null) {
                        continue;
                    }
                    String hay = join(
                            check.getCategory(),
                            check.getEvidenceTopic(),
                            check.getSemanticTopic(),
                            check.getMessage());
                    for (ContractDomainIssueCode code : matchCodes(hay)) {
                        openMap.computeIfAbsent(code, k -> new LinkedHashSet<>())
                                .add(StringUtils.hasText(check.getCheckId())
                                        ? check.getCheckId().trim()
                                        : code.name());
                        if (check.getPaymentPhaseIds() != null) {
                            for (String phaseId : check.getPaymentPhaseIds()) {
                                if (StringUtils.hasText(phaseId)) {
                                    phaseMap.computeIfAbsent(code, k -> new LinkedHashSet<>())
                                            .add(phaseId.trim());
                                }
                            }
                        }
                    }
                }
            }
        }

        // 付款期次存在但尚无事实锚点时，用期次来源 id 回填，避免空 factIds
        if (phases != null && !phases.isEmpty()) {
            LinkedHashSet<String> paymentFacts =
                    factMap.computeIfAbsent(ContractDomainIssueCode.PAYMENT_DUE, k -> new LinkedHashSet<>());
            if (paymentFacts.isEmpty()) {
                for (FactBullet b : bullets) {
                    if (b != null && StringUtils.hasText(b.getId())) {
                        paymentFacts.add(b.getId().trim());
                    }
                }
            }
        }

        List<IssueCandidate> out = new ArrayList<>();
        for (ContractDomainIssueCode code : ContractDomainIssueCode.values()) {
            LinkedHashSet<String> facts = factMap.get(code);
            if (facts == null || facts.isEmpty()) {
                continue;
            }
            out.add(build(
                    code.name(),
                    new ArrayList<>(facts),
                    phaseMap.getOrDefault(code, new LinkedHashSet<>()).stream().toList(),
                    priorityOf(code),
                    openMap.getOrDefault(code, new LinkedHashSet<>()).stream().toList()));
        }
        return out;
    }

    public List<CaseDisputeItem> toDisputeItems(List<IssueCandidate> candidates) {
        List<CaseDisputeItem> out = new ArrayList<>();
        if (candidates == null) {
            return out;
        }
        for (IssueCandidate c : candidates) {
            if (c == null) {
                continue;
            }
            CaseDisputeItem item = new CaseDisputeItem();
            item.setId("D-" + c.issueCode() + "-" + shortId());
            item.setIssueCode(c.issueCode());
            item.setDisputeType("FACT");
            item.setTitle(defaultTitle(c.issueCode()));
            item.setFactBasis("锚定事实：" + String.join("、", c.factIds()));
            item.setFactIds(new ArrayList<>(c.factIds()));
            item.setPaymentPhaseNos(new ArrayList<>(c.paymentPhaseNos()));
            item.setPriority(c.priority());
            item.setOpenConditions(new ArrayList<>(c.openConditions()));
            item.setDescriptionStatus("EMPTY");
            item.setRetrievalQuery(c.issueCode());
            out.add(item);
        }
        return out;
    }

    /**
     * 模型只能改措辞/合并标题；factIds 必须来自工厂候选，禁止无来源发明。
     */
    public List<CaseDisputeItem> mergeModelWording(
            List<IssueCandidate> factoryCandidates, List<CaseDisputeItem> modelItems) {
        List<CaseDisputeItem> base = toDisputeItems(factoryCandidates);
        if (base.isEmpty()) {
            return sanitizeModelFactIds(modelItems, Set.of());
        }
        if (modelItems == null || modelItems.isEmpty()) {
            return base;
        }
        Set<String> allowedFactIds = new LinkedHashSet<>();
        for (IssueCandidate c : factoryCandidates == null ? List.<IssueCandidate>of() : factoryCandidates) {
            if (c != null) {
                allowedFactIds.addAll(c.factIds());
            }
        }
        Map<String, CaseDisputeItem> byCode = new LinkedHashMap<>();
        for (CaseDisputeItem item : base) {
            if (item != null && StringUtils.hasText(item.getIssueCode())) {
                byCode.put(item.getIssueCode(), item);
            }
        }
        for (CaseDisputeItem model : modelItems) {
            if (model == null) {
                continue;
            }
            CaseDisputeItem target = matchByCodeOrTitle(byCode, model);
            if (target == null) {
                continue;
            }
            if (StringUtils.hasText(model.getTitle())) {
                target.setTitle(model.getTitle().trim());
            }
            if (StringUtils.hasText(model.getFactBasis())) {
                target.setFactBasis(model.getFactBasis().trim());
            }
            if (StringUtils.hasText(model.getElaboration())) {
                target.setElaboration(model.getElaboration().trim());
            }
            if (StringUtils.hasText(model.getDisputeType())) {
                target.setDisputeType(model.getDisputeType().trim());
            }
            // 仅保留工厂允许的 factIds
            List<String> kept = new ArrayList<>();
            if (model.getFactIds() != null) {
                for (String id : model.getFactIds()) {
                    if (StringUtils.hasText(id) && allowedFactIds.contains(id.trim())) {
                        kept.add(id.trim());
                    }
                }
            }
            if (!kept.isEmpty()) {
                LinkedHashSet<String> merged = new LinkedHashSet<>(target.getFactIds() == null ? List.of() : target.getFactIds());
                merged.addAll(kept);
                target.setFactIds(new ArrayList<>(merged));
            }
        }
        return new ArrayList<>(byCode.values());
    }

    /** 给已有争点回填工厂 factIds（根治路径 Deterministic 候选对接）。 */
    public List<CaseDisputeItem> attachFactIds(List<CaseDisputeItem> items, List<IssueCandidate> factoryCandidates) {
        if (items == null || items.isEmpty()) {
            return items == null ? List.of() : items;
        }
        Map<String, IssueCandidate> byCode = new LinkedHashMap<>();
        if (factoryCandidates != null) {
            for (IssueCandidate c : factoryCandidates) {
                if (c != null && StringUtils.hasText(c.issueCode())) {
                    byCode.put(c.issueCode(), c);
                }
            }
        }
        for (CaseDisputeItem item : items) {
            if (item == null) {
                continue;
            }
            IssueCandidate matched = resolveCandidate(item, byCode);
            if (matched == null) {
                // 丢弃模型发明的无来源 factIds
                if (item.getFactIds() != null) {
                    item.setFactIds(new ArrayList<>());
                }
                continue;
            }
            item.setIssueCode(matched.issueCode());
            item.setFactIds(new ArrayList<>(matched.factIds()));
            item.setPaymentPhaseNos(new ArrayList<>(matched.paymentPhaseNos()));
            item.setPriority(matched.priority());
            item.setOpenConditions(new ArrayList<>(matched.openConditions()));
        }
        return items;
    }

    private static List<CaseDisputeItem> sanitizeModelFactIds(List<CaseDisputeItem> modelItems, Set<String> allowed) {
        if (modelItems == null) {
            return List.of();
        }
        for (CaseDisputeItem item : modelItems) {
            if (item == null || item.getFactIds() == null) {
                continue;
            }
            List<String> kept = new ArrayList<>();
            for (String id : item.getFactIds()) {
                if (StringUtils.hasText(id) && (allowed.isEmpty() || allowed.contains(id.trim()))) {
                    // allowed 为空表示无工厂候选：清空发明的 factIds
                    if (!allowed.isEmpty()) {
                        kept.add(id.trim());
                    }
                }
            }
            item.setFactIds(kept);
        }
        return modelItems;
    }

    private static IssueCandidate resolveCandidate(CaseDisputeItem item, Map<String, IssueCandidate> byCode) {
        if (StringUtils.hasText(item.getIssueCode()) && byCode.containsKey(item.getIssueCode().trim())) {
            return byCode.get(item.getIssueCode().trim());
        }
        if (StringUtils.hasText(item.getId())) {
            String id = item.getId();
            for (ContractDomainIssueCode code : ContractDomainIssueCode.values()) {
                if (id.contains(code.name()) && byCode.containsKey(code.name())) {
                    return byCode.get(code.name());
                }
            }
            // 兼容画像侧 PRICE_PAYMENT_DUE 等
            if (id.contains("PRICE_PAYMENT") && byCode.containsKey(ContractDomainIssueCode.PAYMENT_DUE.name())) {
                return byCode.get(ContractDomainIssueCode.PAYMENT_DUE.name());
            }
            if (id.contains("QUALITY_DEFECT") && byCode.containsKey(ContractDomainIssueCode.QUALITY_OBJECTION.name())) {
                return byCode.get(ContractDomainIssueCode.QUALITY_OBJECTION.name());
            }
            if (id.contains("DEFAULT_NOTICE") && byCode.containsKey(ContractDomainIssueCode.DEFAULT_DAMAGE.name())) {
                return byCode.get(ContractDomainIssueCode.DEFAULT_DAMAGE.name());
            }
        }
        String title = item.getTitle() == null ? "" : item.getTitle();
        for (ContractDomainIssueCode code : matchCodes(title)) {
            if (byCode.containsKey(code.name())) {
                return byCode.get(code.name());
            }
        }
        return null;
    }

    private static CaseDisputeItem matchByCodeOrTitle(
            Map<String, CaseDisputeItem> byCode, CaseDisputeItem model) {
        if (StringUtils.hasText(model.getIssueCode()) && byCode.containsKey(model.getIssueCode().trim())) {
            return byCode.get(model.getIssueCode().trim());
        }
        for (ContractDomainIssueCode code : matchCodes(model.getTitle())) {
            if (byCode.containsKey(code.name())) {
                return byCode.get(code.name());
            }
        }
        // 顺序兜底：同优先级未匹配时不强制合并
        return null;
    }

    private static List<ContractDomainIssueCode> matchCodes(String raw) {
        String s = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        List<ContractDomainIssueCode> codes = new ArrayList<>();
        if (containsAny(s, "原告", "被告", "当事人", "主体", "签约", "盖章", "party")) {
            codes.add(ContractDomainIssueCode.CONTRACT_PARTY);
        }
        if (containsAny(s, "付款", "价款", "支付", "到期", "欠款", "payment", "price")) {
            codes.add(ContractDomainIssueCode.PAYMENT_DUE);
        }
        if (containsAny(s, "交付", "验收", "收货", "delivery", "acceptance")) {
            codes.add(ContractDomainIssueCode.DELIVERY_ACCEPTANCE);
        }
        if (containsAny(s, "质量", "瑕疵", "缺陷", "异议", "quality", "defect")) {
            codes.add(ContractDomainIssueCode.QUALITY_OBJECTION);
        }
        if (containsAny(s, "发票", "开票", "invoice")) {
            codes.add(ContractDomainIssueCode.INVOICE_DELIVERY);
        }
        if (containsAny(s, "违约", "损失", "违约金", "损害赔偿", "default", "damage")) {
            codes.add(ContractDomainIssueCode.DEFAULT_DAMAGE);
        }
        if (containsAny(s, "时效", "诉讼时效", "limitation")) {
            codes.add(ContractDomainIssueCode.LIMITATION);
        }
        return codes;
    }

    private static boolean containsAny(String haystack, String... tokens) {
        for (String t : tokens) {
            if (haystack.contains(t.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static int priorityOf(ContractDomainIssueCode code) {
        return switch (code) {
            case CONTRACT_PARTY -> 10;
            case PAYMENT_DUE -> 20;
            case DELIVERY_ACCEPTANCE -> 30;
            case QUALITY_OBJECTION -> 40;
            case INVOICE_DELIVERY -> 50;
            case DEFAULT_DAMAGE -> 60;
            case LIMITATION -> 70;
        };
    }

    private static String defaultTitle(String issueCode) {
        return switch (ContractDomainIssueCode.valueOf(issueCode)) {
            case CONTRACT_PARTY -> "合同主体资格与当事人范围";
            case PAYMENT_DUE -> "相应价款付款条件是否成就";
            case DELIVERY_ACCEPTANCE -> "交付/验收条件是否成就";
            case QUALITY_OBJECTION -> "质量异议与价款影响";
            case INVOICE_DELIVERY -> "发票交付义务是否履行";
            case DEFAULT_DAMAGE -> "违约责任与损害赔偿范围";
            case LIMITATION -> "诉讼时效是否经过";
        };
    }

    private static List<String> sanitizeIds(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String id : raw) {
            if (StringUtils.hasText(id)) {
                out.add(id.trim());
            }
        }
        return new ArrayList<>(out);
    }

    private static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (StringUtils.hasText(p)) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
