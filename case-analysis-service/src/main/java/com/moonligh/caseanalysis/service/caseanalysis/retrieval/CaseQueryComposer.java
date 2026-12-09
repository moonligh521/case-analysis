package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.service.caseanalysis.domain.CaseDomainOrchestrator;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 类案/法规 MCP query 分路组装：类案以案由+争点+事实为主；法规以争点+案由为主；法院/法官默认不进类案 query。
 */
@Component
public class CaseQueryComposer {

    private static final String[] CONTRACT_HARD_KEYWORDS = {
            "价款", "金额", "付款", "支付", "验收", "质保", "交付", "欠款", "合同总价", "分期"
    };

    private final PkuLawProperties properties;
    private final CaseDomainOrchestrator domainOrchestrator;

    /** 保留给轻量单测/离线工具的构造入口；生产环境由 Spring 注入完整场景编排器。 */
    public CaseQueryComposer(PkuLawProperties properties) {
        this(properties, null);
    }

    @Autowired
    public CaseQueryComposer(PkuLawProperties properties, CaseDomainOrchestrator domainOrchestrator) {
        this.properties = properties;
        this.domainOrchestrator = domainOrchestrator;
    }

    /** 成果层或全案类案检索 query。 */
    public String similarCaseQuery(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute) {
        if (doc == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendSection(sb, "案由", truncate(causeOfAction(doc), 30));
        appendSection(sb, "场景要件", domainFocus(doc.getOrganize()));
        appendSection(sb, "已确认要件", confirmedElements(doc.getOrganize()));
        appendDisputes(sb, doc, dispute);
        appendFacts(sb, doc);
        appendEvidenceHardFacts(sb, doc);
        appendOptionalCourt(sb, doc);
        return cap(sb.toString());
    }

    /** 法规语义检索 query；focus 为空时取 dispute 的 title，忽略模型 retrievalQuery。 */
    public String statuteQuery(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, String focus) {
        if (doc == null) {
            return focus == null ? "" : focus.trim();
        }
        StringBuilder sb = new StringBuilder();
        String focusText = resolveFocus(dispute, focus, doc);
        if (StringUtils.hasText(focusText)) {
            sb.append(focusText.trim());
        }
        appendLabeled(sb, "案由", causeOfAction(doc));
        appendLabeled(sb, "场景要件", domainFocus(doc.getOrganize()));
        appendLabeled(sb, "已确认要件", confirmedElements(doc.getOrganize()));
        return capStatute(sb.toString());
    }

    /** 法规双路 primary：争点摘要 + 案由（无法院法官）。 */
    public String statutePrimaryQuery(CaseAnalysisSessionDocument doc) {
        return statuteQuery(doc, null, summarizeDisputes(doc));
    }

    /** 裁判预测同院样本的短关键词，不混入长事实或法官信息。 */
    public String judgmentSampleQuery(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendLabeled(sb, "案由", truncate(causeOfAction(doc), 30));
        appendSection(sb, "争点", truncate(summarizeDisputes(doc), 80));
        return capStatute(sb.toString());
    }

    private String domainFocus(CaseOrganizeSnapshot organize) {
        if (domainOrchestrator != null) {
            return domainOrchestrator.retrievalFocus(organize);
        }
        if (organize == null || organize.getScenarioTypes() == null) return "";
        List<String> focus = new ArrayList<>();
        if (organize.getScenarioTypes().contains("CONTRACT")) focus.add("合同履行、付款、违约");
        if (organize.getScenarioTypes().contains("TORT")) focus.add("侵权行为、损害、因果关系、责任");
        return String.join("；", focus);
    }

    private static String confirmedElements(CaseOrganizeSnapshot organize) {
        if (organize == null) return "";
        List<String> names = new ArrayList<>();
        if (organize.getElements() != null && !organize.getElements().isEmpty()) {
            organize.getElements().stream()
                    .filter(java.util.Objects::nonNull)
                    .filter(element -> element.getSupportStatus() == SupportStatus.SUPPORTED
                            || element.getSupportStatus() == SupportStatus.PARTIALLY_SUPPORTED)
                    .map(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement::getName)
                    .filter(StringUtils::hasText)
                    .forEach(names::add);
            return String.join("、", names);
        }
        return "";
    }

    private void appendDisputes(StringBuilder sb, CaseAnalysisSessionDocument doc, CaseDisputeItem single) {
        List<String> lines = new ArrayList<>();
        int max = Math.max(1, properties.getCaseQueryMaxDisputes());
        if (single != null) {
            lines.add(formatDisputeLine(single));
        } else if (doc.getDisputes() != null) {
            for (CaseDisputeItem d : doc.getDisputes()) {
                if (d == null) {
                    continue;
                }
                lines.add(formatDisputeLine(d));
                if (lines.size() >= max) {
                    break;
                }
            }
        }
        if (lines.isEmpty() && doc.getSync() != null && StringUtils.hasText(doc.getSync().getAnalysisFocus())) {
            lines.add(truncate(doc.getSync().getAnalysisFocus().trim(), 80));
        }
        if (!lines.isEmpty()) {
            appendSection(sb, "争点", String.join("；", lines));
        }
    }

    private static String formatDisputeLine(CaseDisputeItem d) {
        String title = d.getTitle() == null ? "" : d.getTitle().trim();
        if (StringUtils.hasText(title)) {
            return truncate(title, 80);
        }
        String fact = d.getFactBasis() == null ? "" : d.getFactBasis().trim();
        return truncate(fact, 80);
    }

    private void appendFacts(StringBuilder sb, CaseAnalysisSessionDocument doc) {
        List<String> facts = new ArrayList<>();
        CaseOrganizeSnapshot org = doc.getOrganize();
        if (org != null && org.getPropositions() != null && !org.getPropositions().isEmpty()) {
            org.getPropositions().stream()
                    .filter(java.util.Objects::nonNull)
                    .filter(proposition -> proposition.getStatus() == SupportStatus.SUPPORTED
                            || proposition.getStatus() == SupportStatus.PARTIALLY_SUPPORTED)
                    .map(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition::getText)
                    .filter(StringUtils::hasText)
                    .limit(Math.max(1, properties.getCaseQueryMaxFacts()))
                    .map(value -> truncate(value, 120))
                    .forEach(facts::add);
        } else if (org != null && org.getFacts() != null) {
            for (String f : org.getFacts()) {
                if (!StringUtils.hasText(f)) {
                    continue;
                }
                facts.add(truncate(f.trim(), 120));
                if (facts.size() >= Math.max(1, properties.getCaseQueryMaxFacts())) {
                    break;
                }
            }
        }
        if (facts.isEmpty() && doc.getSync() != null && StringUtils.hasText(doc.getSync().getSummary())) {
            facts.add(truncate(doc.getSync().getSummary().trim(), 400));
        }
        if (!facts.isEmpty()) {
            appendSection(sb, "关键事实", String.join("；", facts));
        }
    }

    private void appendEvidenceHardFacts(StringBuilder sb, CaseAnalysisSessionDocument doc) {
        if (doc.getSync() == null || doc.getSync().getAttachmentDigest() == null) {
            return;
        }
        Set<String> picked = new LinkedHashSet<>();
        int max = 4;
        for (String digest : doc.getSync().getAttachmentDigest()) {
            if (!StringUtils.hasText(digest)) {
                continue;
            }
            for (String line : digest.split("\n")) {
                if (!StringUtils.hasText(line)) {
                    continue;
                }
                String t = line.trim();
                if (t.contains("【存疑】")) {
                    continue;
                }
                boolean hit = false;
                for (String kw : CONTRACT_HARD_KEYWORDS) {
                    if (t.contains(kw)) {
                        hit = true;
                        break;
                    }
                }
                if (!hit && (t.contains("【交易/合同】") || t.contains("【履约事件】"))) {
                    hit = true;
                }
                if (hit) {
                    String snippet = truncate(t.replaceAll("【[^】]+】", ""), 80);
                    if (StringUtils.hasText(snippet)) {
                        picked.add(snippet);
                    }
                }
                if (picked.size() >= max) {
                    break;
                }
            }
            if (picked.size() >= max) {
                break;
            }
        }
        if (!picked.isEmpty()) {
            appendSection(sb, "材料要素", String.join("；", picked));
        }
    }

    private void appendOptionalCourt(StringBuilder sb, CaseAnalysisSessionDocument doc) {
        if (doc.getSync() == null) {
            return;
        }
        if (properties.isCaseQueryIncludeCourt()) {
            appendLabeled(sb, "承办法院", doc.getSync().getCourt());
        }
        if (properties.isCaseQueryIncludeJudge()) {
            appendLabeled(sb, "承办法官", doc.getSync().getJudge());
        }
    }

    private static String resolveFocus(CaseDisputeItem dispute, String focus, CaseAnalysisSessionDocument doc) {
        if (StringUtils.hasText(focus)) {
            return focus.trim();
        }
        if (dispute != null) {
            if (StringUtils.hasText(dispute.getTitle())) {
                return dispute.getTitle().trim();
            }
            if (StringUtils.hasText(dispute.getFactBasis())) {
                return dispute.getFactBasis().trim();
            }
        }
        return summarizeDisputes(doc);
    }

    private static String summarizeDisputes(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getDisputes() == null || doc.getDisputes().isEmpty()) {
            if (doc != null && doc.getSync() != null && StringUtils.hasText(doc.getSync().getSummary())) {
                return truncate(doc.getSync().getSummary().trim(), 200);
            }
            return "民事纠纷";
        }
        List<String> parts = new ArrayList<>();
        for (CaseDisputeItem d : doc.getDisputes()) {
            if (d == null) {
                continue;
            }
            parts.add(formatDisputeLine(d));
            if (parts.size() >= 3) {
                break;
            }
        }
        return String.join("；", parts);
    }

    private static String causeOfAction(CaseAnalysisSessionDocument doc) {
        if (doc.getOrganize() == null) {
            return null;
        }
        return doc.getOrganize().getCauseOfAction();
    }

    private static void appendSection(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(label).append('：').append(value.trim());
    }

    private static void appendLabeled(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        String t = value.trim();
        if (sb.indexOf(t) >= 0) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(label).append('：').append(t);
    }

    private String cap(String text) {
        int max = Math.max(200, properties.getCaseQueryMaxChars());
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private String capStatute(String text) {
        int max = Math.min(800, Math.max(200, properties.getCaseQueryMaxChars()));
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static String truncate(String s, int max) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }
}
