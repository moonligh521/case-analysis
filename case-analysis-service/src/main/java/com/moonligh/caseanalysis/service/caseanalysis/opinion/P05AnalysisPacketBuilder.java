package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityLevel;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.ResolvedIssueRule;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.FactAnchor;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.PaymentConditionProfile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 构建 P05 最小充分分析包，并按输入汉字上限切批。 */
@Component
public class P05AnalysisPacketBuilder {

    private static final Map<String, Integer> OUTPUT_CONTRACT = Map.of(
            "claimantViewMax", 180,
            "respondentViewMax", 180,
            "preliminaryViewMax", 240);

    public List<List<P05IssuePacket>> buildBatches(
            ContractIssueProfile profile,
            LegalResearchSnapshot snapshot,
            List<CaseDisputeItem> candidates,
            P05ModelPolicy policy) {
        List<P05IssuePacket> all = new ArrayList<>();
        if (candidates == null) {
            return List.of();
        }
        for (CaseDisputeItem d : candidates) {
            if (d == null || !StringUtils.hasText(d.getId())) {
                continue;
            }
            all.add(buildOne(profile, snapshot, d));
        }
        int maxHanzi = policy == null ? 3200 : Math.max(500, policy.getMaxInputHanzi());
        int maxBatches = policy == null ? 2 : Math.max(1, Math.min(2, policy.getMaxBatches()));
        return split(all, maxHanzi, maxBatches);
    }

    public P05IssuePacket buildOne(
            ContractIssueProfile profile, LegalResearchSnapshot snapshot, CaseDisputeItem d) {
        ContractIssueType type = parseType(d.getId());
        String factBasis = truncate(buildFactBasis(d, profile, type), 360);
        List<Map<String, Object>> payments = relatedPayments(profile, type);
        List<String> pending = relatedPending(profile, type);
        ResolvedIssueRule rule = findRule(type, snapshot);
        List<String> guards = rule == null || rule.conclusionGuards() == null
                ? List.of()
                : List.copyOf(rule.conclusionGuards());
        List<Map<String, Object>> authority = authorityFor(rule, snapshot);
        return new P05IssuePacket(
                d.getId(),
                d.getTitle(),
                factBasis,
                payments,
                pending,
                authority,
                guards,
                OUTPUT_CONTRACT);
    }

    public int estimateHanzi(List<P05IssuePacket> packets) {
        int n = 0;
        if (packets == null) {
            return 0;
        }
        for (P05IssuePacket p : packets) {
            if (p == null) {
                continue;
            }
            n += len(p.issueId()) + len(p.title()) + len(p.factBasis());
            if (p.pendingChecks() != null) {
                for (String s : p.pendingChecks()) {
                    n += len(s);
                }
            }
            if (p.conclusionGuards() != null) {
                for (String s : p.conclusionGuards()) {
                    n += len(s);
                }
            }
            if (p.authority() != null) {
                for (Map<String, Object> a : p.authority()) {
                    if (a != null) {
                        n += len(String.valueOf(a.getOrDefault("citationText", "")));
                        n += len(String.valueOf(a.getOrDefault("articleId", "")));
                    }
                }
            }
            if (p.paymentConditions() != null) {
                n += p.paymentConditions().size() * 40;
            }
        }
        return n;
    }

    private List<List<P05IssuePacket>> split(List<P05IssuePacket> all, int maxHanzi, int maxBatches) {
        if (all.isEmpty()) {
            return List.of();
        }
        // 3+ 争点强制至少两批，避免单次批量把生成墙钟打满后整页失败
        boolean forceSplit = all.size() >= 3 && maxBatches >= 2;
        if ((!forceSplit && estimateHanzi(all) <= maxHanzi) || all.size() == 1 || maxBatches <= 1) {
            return List.of(List.copyOf(all));
        }
        int mid = Math.max(1, all.size() / 2);
        List<P05IssuePacket> a = all.subList(0, mid);
        List<P05IssuePacket> b = all.subList(mid, all.size());
        return List.of(List.copyOf(a), List.copyOf(b));
    }

    private static String buildFactBasis(
            CaseDisputeItem d, ContractIssueProfile profile, ContractIssueType type) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(d.getFactBasis())) {
            sb.append(d.getFactBasis().trim());
        }
        if (profile != null && profile.factAnchors() != null) {
            int added = 0;
            for (FactAnchor a : profile.factAnchors()) {
                if (a == null || !anchorMatches(type, a)) {
                    continue;
                }
                if (added >= 3) {
                    break;
                }
                if (sb.length() > 0) {
                    sb.append('；');
                }
                sb.append(a.factId() == null ? "" : a.factId());
                if (a.pageNo() != null) {
                    sb.append("@p").append(a.pageNo());
                }
                if (StringUtils.hasText(a.text())) {
                    sb.append(':').append(truncate(a.text(), 80));
                }
                added++;
            }
        }
        return sb.toString();
    }

    private static boolean anchorMatches(ContractIssueType type, FactAnchor a) {
        if (type == null || a == null) {
            return true;
        }
        String blob = ((a.text() == null ? "" : a.text()) + " " + (a.sourceKind() == null ? "" : a.sourceKind()))
                .toLowerCase();
        return switch (type) {
            case PRICE_PAYMENT_DUE -> blob.contains("付") || blob.contains("款") || blob.contains("payment");
            case DELIVERY_ACCEPTANCE -> blob.contains("验") || blob.contains("交") || blob.contains("accept");
            case WARRANTY_RETENTION -> blob.contains("质保") || blob.contains("保修");
            case THIRD_PARTY_PAYMENT_CONDITION -> blob.contains("项目") || blob.contains("回款") || blob.contains("第三方");
            case QUALITY_DEFECT -> blob.contains("质量") || blob.contains("缺陷");
            case DEFAULT_NOTICE -> blob.contains("催告") || blob.contains("通知") || blob.contains("违约");
        };
    }

    private static List<Map<String, Object>> relatedPayments(ContractIssueProfile profile, ContractIssueType type) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (profile == null || profile.paymentConditions() == null) {
            return out;
        }
        boolean paymentRelated = type == null
                || type == ContractIssueType.PRICE_PAYMENT_DUE
                || type == ContractIssueType.THIRD_PARTY_PAYMENT_CONDITION
                || type == ContractIssueType.WARRANTY_RETENTION;
        if (!paymentRelated) {
            return out;
        }
        for (PaymentConditionProfile p : profile.paymentConditions()) {
            if (p == null || out.size() >= 4) {
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("phaseId", p.phaseId());
            row.put("amountOrRatio", p.amountOrRatio());
            row.put("conditionStatus", p.conditionStatus() == null ? null : p.conditionStatus().name());
            row.put("paidStatus", p.paidStatus() == null ? null : p.paidStatus().name());
            out.add(row);
        }
        return out;
    }

    private static List<String> relatedPending(ContractIssueProfile profile, ContractIssueType type) {
        List<String> out = new ArrayList<>();
        if (profile == null || profile.pendingCheckIds() == null) {
            return out;
        }
        for (String id : profile.pendingCheckIds()) {
            if (!StringUtils.hasText(id) || out.size() >= 6) {
                break;
            }
            out.add(id.trim());
        }
        return out;
    }

    private static List<Map<String, Object>> authorityFor(ResolvedIssueRule rule, LegalResearchSnapshot snapshot) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rule == null || rule.citations() == null) {
            return out;
        }
        for (AuthorityCitation c : rule.citations()) {
            if (c == null || c.level() != AuthorityLevel.A_PRIMARY) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("articleId", c.articleId());
            row.put("citationText", c.citationText());
            row.put("articleNo", c.articleNo());
            out.add(row);
        }
        if (out.isEmpty() && snapshot != null && snapshot.citations() != null) {
            for (AuthorityCitation c : snapshot.citations()) {
                if (c == null || c.level() != AuthorityLevel.A_PRIMARY) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("articleId", c.articleId());
                row.put("citationText", c.citationText());
                row.put("articleNo", c.articleNo());
                out.add(row);
                if (out.size() >= 2) {
                    break;
                }
            }
        }
        return out;
    }

    private static ResolvedIssueRule findRule(ContractIssueType type, LegalResearchSnapshot snapshot) {
        if (type == null || snapshot == null || snapshot.resolvedRules() == null) {
            return null;
        }
        for (ResolvedIssueRule rule : snapshot.resolvedRules()) {
            if (rule != null && rule.issueType() == type) {
                return rule;
            }
        }
        return null;
    }

    static ContractIssueType parseType(String issueId) {
        if (!StringUtils.hasText(issueId) || !issueId.startsWith("D-")) {
            return null;
        }
        String[] parts = issueId.split("-");
        if (parts.length < 2) {
            return null;
        }
        try {
            return ContractIssueType.valueOf(parts[1]);
        } catch (Exception e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        if (!StringUtils.hasText(s) || s.length() <= max) {
            return s == null ? "" : s;
        }
        return s.substring(0, max);
    }

    private static int len(String s) {
        return s == null ? 0 : s.length();
    }
}
