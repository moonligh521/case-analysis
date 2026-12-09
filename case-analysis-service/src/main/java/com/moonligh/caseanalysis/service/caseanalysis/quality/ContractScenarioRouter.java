package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 根据确认材料 fact pack 特征路由合同能力，不按案由名称硬判。 */
@Component
@RequiredArgsConstructor
public class ContractScenarioRouter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public Set<ContractCapability> route(CaseSyncSnapshot sync) {
        Set<ContractCapability> caps = EnumSet.noneOf(ContractCapability.class);
        if (sync == null) {
            caps.add(ContractCapability.GENERIC_CONTRACT);
            return caps;
        }
        scanPacks(sync, caps);
        String summary = String.valueOf(sync.getSummary());
        if (summary.contains("借款") || summary.contains("贷款") || summary.contains("还款")) {
            caps.add(ContractCapability.LOAN_REPAYMENT);
        }
        if (summary.contains("租赁") || summary.contains("租金") || summary.contains("押金")) {
            caps.add(ContractCapability.LEASE_RENT);
        }
        if (caps.isEmpty()) {
            caps.add(ContractCapability.GENERIC_CONTRACT);
        }
        return caps;
    }

    private static void scanPacks(CaseSyncSnapshot sync, Set<ContractCapability> caps) {
        if (sync.getAttachmentFactPacks() == null) {
            return;
        }
        for (String pack : sync.getAttachmentFactPacks()) {
            if (!StringUtils.hasText(pack)) {
                continue;
            }
            try {
                JsonNode root = MAPPER.readTree(pack);
                JsonNode facts = root.path("facts");
                if (facts.isArray()) {
                    for (JsonNode fact : facts) {
                        String type = fact.path("type").asText("").toUpperCase();
                        String quote = fact.path("quote").asText("") + fact.path("payload").toString();
                        switch (type) {
                            case "PAYMENT" -> caps.add(ContractCapability.PAYMENT_SCHEDULE);
                            case "ACCEPTANCE", "DELIVERY" -> caps.add(ContractCapability.DELIVERY_OR_ACCEPTANCE);
                            case "WARRANTY" -> caps.add(ContractCapability.WARRANTY_OR_RETENTION);
                            case "INVOICE" -> caps.add(ContractCapability.INVOICE_OR_TAX);
                            case "SETTLEMENT", "RECONCILIATION" -> caps.add(ContractCapability.SETTLEMENT_OR_RECONCILIATION);
                            default -> { }
                        }
                        if (quote.contains("补充协议") || quote.contains("变更") || quote.contains("订单")) {
                            caps.add(ContractCapability.CHANGE_OR_SUPPLEMENT);
                        }
                        if (quote.contains("解除") || quote.contains("终止")) {
                            caps.add(ContractCapability.TERMINATION_OR_RESCISSION);
                        }
                        if (quote.contains("发票") || quote.contains("税")) {
                            caps.add(ContractCapability.INVOICE_OR_TAX);
                        }
                        if (quote.contains("验收") || quote.contains("交付") || quote.contains("签收") || quote.contains("整改")) {
                            caps.add(ContractCapability.DELIVERY_OR_ACCEPTANCE);
                        }
                        if (quote.contains("质保") || quote.contains("保证金")) {
                            caps.add(ContractCapability.WARRANTY_OR_RETENTION);
                        }
                        if (quote.contains("对账") || quote.contains("结算") || quote.contains("催款")) {
                            caps.add(ContractCapability.SETTLEMENT_OR_RECONCILIATION);
                        }
                    }
                }
                JsonNode terms = root.path("transaction").path("paymentTerms");
                if (terms.isArray() && !terms.isEmpty()) {
                    caps.add(ContractCapability.PAYMENT_SCHEDULE);
                }
            } catch (Exception ignored) {
                // 非 JSON 包跳过
            }
        }
    }

    public static boolean requiresPaymentGuard(Set<ContractCapability> caps, P03EvidenceLedger ledger) {
        return caps.contains(ContractCapability.PAYMENT_SCHEDULE) && ledger.hasPaymentPlan();
    }
}
