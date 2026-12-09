package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessItem;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessReport;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * 统一的事实完整性画像。不把“缺少某字段”写死在某一份 Prompt 中：每个案由只声明要素，
 * 编排、人工复核和评测都消费同一份报告。
 */
@Component
public class FactCompletenessProfiler {

    public FactCompletenessReport profile(String cause, Collection<EvidenceFact> facts) {
        List<EvidenceFact> source = facts == null ? List.of() : new ArrayList<>(facts);
        String normalized = cause == null ? "" : cause.toLowerCase(Locale.ROOT);
        if (has(source, "CONTRACT_PAYMENT_PHASE") || normalized.contains("合同")) {
            return contract(source);
        }
        if (normalized.contains("侵权") || has(source, "TORT_ACT")) {
            return tort(source);
        }
        return general(source);
    }

    private FactCompletenessReport contract(List<EvidenceFact> facts) {
        FactCompletenessReport report = base("CONTRACT_V1");
        add(report, "PARTIES", facts, "PARTY", "补充合同相对方及其诉讼角色。");
        add(report, "CONTRACT_SUBJECT", facts, "CONTRACT_SUBJECT", "补充合同标的、编号或核心义务。");
        add(report, "PRICE", facts, "CONTRACT_PRICE", "补充合同价款及币种。");
        add(report, "PAYMENT_PLAN", facts, "CONTRACT_PAYMENT_PHASE", "逐期抽取期次、比例/金额、触发条件、付款期限和原文定位。");
        add(report, "PERFORMANCE", facts, "CONTRACT_PERFORMANCE", "补充交付、验收、开票、履行的材料依据。");
        add(report, "BREACH", facts, "CONTRACT_BREACH", "补充违约行为、到期状态及对方抗辩来源。");
        finish(report);
        return report;
    }

    private FactCompletenessReport tort(List<EvidenceFact> facts) {
        FactCompletenessReport report = base("TORT_V2");
        add(report, "PARTIES", facts, "PARTY", "补充行为人、受害人及责任主体。");
        add(report, "TORT_ACT", facts, "TORT_ACT", "补充被主张侵权行为与发生时间地点。");
        add(report, "DAMAGE", facts, "TORT_DAMAGE", "补充损害结果、金额及证明材料。");
        add(report, "CAUSATION", facts, "TORT_CAUSATION", "补充行为与损害的因果链；不能由主张直接推定。");
        add(report, "FAULT", facts, "TORT_FAULT", "补充过错、免责或过失相抵线索。");
        add(report, "LIABLE_SUBJECT", facts, "TORT_LIABLE_SUBJECT", "补充行为人、管理人、雇主、生产者等责任主体及关联依据。");
        add(report, "DAMAGE_BASIS", facts, "TORT_DAMAGE_BASIS", "补充医疗、维修、鉴定、收入损失等损失计算依据及原件定位。");
        add(report, "LIMITATION", facts, "TORT_LIMITATION", "补充损害发生、知悉权利受损与起诉/催告时间，以核验时效。" );
        finish(report);
        return report;
    }

    private FactCompletenessReport general(List<EvidenceFact> facts) {
        FactCompletenessReport report = base("GENERAL_V1");
        add(report, "PARTIES", facts, "PARTY", "补充主体及其角色。");
        add(report, "CORE_FACTS", facts, "CASE_FACT", "补充关键事实及原始材料定位。");
        add(report, "CLAIMS", facts, "CLAIM", "补充诉请/抗辩及其来源。");
        finish(report);
        return report;
    }

    private static FactCompletenessReport base(String profile) {
        FactCompletenessReport r = new FactCompletenessReport();
        r.setProfileCode(profile);
        return r;
    }

    private static void add(FactCompletenessReport report, String key, List<EvidenceFact> facts,
            String factType, String action) {
        List<EvidenceFact> matching = facts.stream().filter(f -> factType.equals(f.getType())).toList();
        FactCompletenessItem item = new FactCompletenessItem();
        item.setKey(key);
        item.setFactIds(matching.stream().map(EvidenceFact::getId).toList());
        long confirmed = matching.stream().filter(f -> f.getStatus() == KnowledgeStatus.CONFIRMED).count();
        item.setStatus(matching.isEmpty() ? "MISSING" : confirmed == matching.size() ? "COMPLETE" : "PARTIAL");
        item.setAction(action);
        report.getItems().add(item);
        if (!"COMPLETE".equals(item.getStatus())) {
            report.getDirectedRetryHints().add(key + "：" + action);
        }
    }

    private static boolean has(Collection<EvidenceFact> facts, String type) {
        return facts.stream().anyMatch(f -> type.equals(f.getType()));
    }

    private static void finish(FactCompletenessReport report) {
        boolean missing = report.getItems().stream().anyMatch(i -> "MISSING".equals(i.getStatus()));
        boolean partial = report.getItems().stream().anyMatch(i -> "PARTIAL".equals(i.getStatus()));
        report.setOverallStatus(missing ? "MISSING" : partial ? "PARTIAL" : "COMPLETE");
    }
}
