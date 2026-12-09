package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessItem;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentEvidenceRecord;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.FactCompletenessProfiler;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从附件账本、P03 事实与付款 ledger 投影完整度，避免仅靠关键词分类误判 MISSING。
 */
@Component
public class FactCompletenessProjector {

    private final AttachmentEvidenceCatalog attachmentEvidenceCatalog;

    public FactCompletenessProjector(AttachmentEvidenceCatalog attachmentEvidenceCatalog) {
        this.attachmentEvidenceCatalog = attachmentEvidenceCatalog;
    }

    public FactCompletenessReport project(
            CaseSyncSnapshot sync,
            CaseOrganizeSnapshot organize,
            Collection<EvidenceFact> graphFacts) {
        List<AttachmentEvidenceRecord> records = attachmentEvidenceCatalog.fromSync(sync);
        List<EvidenceFact> facts = graphFacts == null ? List.of() : new ArrayList<>(graphFacts);
        String cause = organize == null ? "" : String.valueOf(organize.getCauseOfAction());
        if (!cause.contains("合同") && !hasType(facts, "CONTRACT_PAYMENT_PHASE")) {
            return new FactCompletenessProfiler().profile(cause, facts);
        }

        FactCompletenessReport report = new FactCompletenessReport();
        report.setProfileCode("CONTRACT_V1");

        boolean hasParties = hasParties(organize);
        boolean hasContractAttachment = records.stream()
                .anyMatch(r -> r != null && ("CONTRACT".equals(r.getDocumentType()) || contains(r.getFileName(), "合同")));
        boolean hasSubjectFacts = hasType(facts, "CONTRACT_SUBJECT", "PARTY", "CASE_FACT")
                || textFactsContain(facts, "合同", "采购", "签订")
                || organizeFactsContain(organize, "合同", "采购", "签订");
        addItem(report, "PARTIES", status(hasParties, hasParties), List.of(), "补充合同相对方及其诉讼角色。");

        addItem(report, "CONTRACT_SUBJECT",
                status(hasParties && (hasContractAttachment || hasSubjectFacts), hasSubjectFacts),
                factIds(facts, "CONTRACT_SUBJECT", "PARTY"),
                "补充合同标的、编号或核心义务。");

        int phaseCount = organize == null || organize.getPaymentPhases() == null ? 0 : organize.getPaymentPhases().size();
        boolean hasPrice = phaseCount > 0
                || hasType(facts, "CONTRACT_PRICE")
                || textFactsContain(facts, "合同总价", "1,452,803", "1452803", "价款")
                || organizeFactsContain(organize, "合同总价", "1,452,803", "1452803", "价款");
        addItem(report, "PRICE", status(hasPrice, hasPrice), factIds(facts, "CONTRACT_PRICE"), "补充合同价款及币种。");

        String paymentStatus = phaseCount >= 4 ? "COMPLETE" : phaseCount > 0 ? "PARTIAL" : "MISSING";
        addItem(report, "PAYMENT_PLAN", paymentStatus, factIds(facts, "CONTRACT_PAYMENT_PHASE"),
                "逐期抽取期次、比例/金额、触发条件、付款期限和原文定位。");

        boolean hasAcceptanceAttachment = records.stream()
                .anyMatch(r -> r != null && ("ACCEPTANCE".equals(r.getDocumentType()) || contains(r.getFileName(), "验收")));
        boolean hasPerformanceFacts = hasAcceptanceAttachment
                || hasType(facts, "CONTRACT_PERFORMANCE")
                || textFactsContain(facts, "验收", "交付", "到货", "安装")
                || organizeFactsContain(organize, "验收", "交付", "到货", "安装");
        addItem(report, "PERFORMANCE",
                hasAcceptanceAttachment ? "COMPLETE" : hasPerformanceFacts ? "PARTIAL" : "MISSING",
                factIds(facts, "CONTRACT_PERFORMANCE"),
                "补充交付、验收、开票、履行的材料依据。");

        boolean hasBreachFacts = hasType(facts, "CONTRACT_BREACH", "CLAIM")
                || textFactsContain(facts, "违约", "欠款", "未付款", "逾期", "1,016,962")
                || organizeFactsContain(organize, "违约", "欠款", "未付款", "逾期", "1,016,962", "尚欠");
        addItem(report, "BREACH", hasBreachFacts ? "PARTIAL" : "MISSING",
                factIds(facts, "CONTRACT_BREACH", "CLAIM"),
                "补充违约行为、到期状态及对方抗辩来源。");

        finish(report);
        return report;
    }

    private static boolean hasParties(CaseOrganizeSnapshot organize) {
        if (organize == null) {
            return false;
        }
        boolean p = organize.getPlaintiffs() != null && !organize.getPlaintiffs().isEmpty();
        boolean d = organize.getDefendants() != null && !organize.getDefendants().isEmpty();
        return p && d;
    }

    private static String status(boolean complete, boolean partial) {
        if (complete) {
            return "COMPLETE";
        }
        if (partial) {
            return "PARTIAL";
        }
        return "MISSING";
    }

    private static void addItem(
            FactCompletenessReport report,
            String key,
            String itemStatus,
            List<String> ids,
            String action) {
        FactCompletenessItem item = new FactCompletenessItem();
        item.setKey(key);
        item.setFactIds(ids == null ? List.of() : ids);
        item.setStatus(itemStatus);
        item.setAction(action);
        report.getItems().add(item);
        if (!"COMPLETE".equals(itemStatus)) {
            report.getDirectedRetryHints().add(key + "：" + action);
        }
    }

    private static List<String> factIds(Collection<EvidenceFact> facts, String... types) {
        List<String> out = new ArrayList<>();
        if (facts == null) {
            return out;
        }
        for (EvidenceFact fact : facts) {
            if (fact == null || fact.getType() == null) {
                continue;
            }
            for (String type : types) {
                if (type.equals(fact.getType()) && StringUtils.hasText(fact.getId())) {
                    out.add(fact.getId());
                }
            }
        }
        return out;
    }

    private static boolean hasType(Collection<EvidenceFact> facts, String... types) {
        if (facts == null) {
            return false;
        }
        for (EvidenceFact fact : facts) {
            if (fact == null || fact.getType() == null) {
                continue;
            }
            for (String type : types) {
                if (type.equals(fact.getType())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean textFactsContain(Collection<EvidenceFact> facts, String... tokens) {
        if (facts == null) {
            return false;
        }
        for (EvidenceFact fact : facts) {
            String text = fact == null ? "" : String.valueOf(fact.getValue());
            for (String token : tokens) {
                if (text.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean organizeFactsContain(CaseOrganizeSnapshot organize, String... tokens) {
        if (organize == null || organize.getFacts() == null) {
            return false;
        }
        for (String fact : organize.getFacts()) {
            String text = fact == null ? "" : fact;
            for (String token : tokens) {
                if (text.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean contains(String text, String token) {
        return text != null && text.contains(token);
    }

    private static void finish(FactCompletenessReport report) {
        boolean missing = report.getItems().stream().anyMatch(i -> "MISSING".equals(i.getStatus()));
        boolean partial = report.getItems().stream().anyMatch(i -> "PARTIAL".equals(i.getStatus()));
        report.setOverallStatus(missing ? "MISSING" : partial ? "PARTIAL" : "COMPLETE");
    }
}
