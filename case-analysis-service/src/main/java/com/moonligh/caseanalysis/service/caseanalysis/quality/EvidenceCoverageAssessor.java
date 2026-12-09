package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.springframework.util.StringUtils;

/** 基于原子事实类型/载荷判定缺口是否已被实际证据覆盖。 */
final class EvidenceCoverageAssessor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EvidenceCoverageAssessor() {}

    static EvidenceSufficiency assessUpstreamReceipt(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        EvidenceSufficiency fromPacks = scanPacks(sync, (type, payload, quote) -> {
            if ("PAYMENT_RECEIPT".equals(type)
                    && "ACTUAL_PAYMENT".equals(payload.path("event").asText(""))) {
                return EvidenceSufficiency.PRESENT;
            }
            if ("PAYMENT".equals(type) && payload.path("event").asText("").isEmpty()) {
                return EvidenceSufficiency.CONDITION_ONLY;
            }
            return null;
        });
        if (fromPacks == EvidenceSufficiency.PRESENT) {
            return EvidenceSufficiency.PRESENT;
        }
        if (hasLedgerType(facts, "PAYMENT_RECEIPT")) {
            return EvidenceSufficiency.PRESENT;
        }
        if (fromPacks == EvidenceSufficiency.CONDITION_ONLY || hasContractPaymentCondition(facts)) {
            return EvidenceSufficiency.CONDITION_ONLY;
        }
        return EvidenceSufficiency.MISSING;
    }

    static EvidenceSufficiency assessInvoiceDelivery(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        EvidenceSufficiency fromPacks = scanPacks(sync, (type, payload, quote) -> {
            if ("INVOICE".equals(type)
                    && (StringUtils.hasText(payload.path("invoiceNo").asText(null))
                            || StringUtils.hasText(payload.path("invoiceDate").asText(null)))) {
                return EvidenceSufficiency.PRESENT;
            }
            if ("DELIVERY_RECEIPT".equals(type)) {
                return EvidenceSufficiency.PRESENT;
            }
            if ("INVOICE".equals(type) || quote.contains("应开具发票") || quote.contains("开票后")) {
                return EvidenceSufficiency.CONDITION_ONLY;
            }
            return null;
        });
        if (fromPacks == EvidenceSufficiency.PRESENT) {
            return EvidenceSufficiency.PRESENT;
        }
        if (fromPacks == EvidenceSufficiency.CONDITION_ONLY) {
            return EvidenceSufficiency.CONDITION_ONLY;
        }
        return EvidenceSufficiency.MISSING;
    }

    static EvidenceSufficiency assessDefendantPaymentFlow(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        EvidenceSufficiency fromPacks = scanPacks(sync, (type, payload, quote) -> {
            if ("PAYMENT_RECEIPT".equals(type) && StringUtils.hasText(payload.path("payer").asText(null))) {
                return EvidenceSufficiency.PRESENT;
            }
            if (quote.contains("银行账号") || quote.contains("开户行") || quote.contains("乙方账户")) {
                return EvidenceSufficiency.MENTION_ONLY;
            }
            return null;
        });
        if (fromPacks == EvidenceSufficiency.PRESENT) {
            return EvidenceSufficiency.PRESENT;
        }
        if (fromPacks == EvidenceSufficiency.MENTION_ONLY || mentionsBankAccountOnly(facts)) {
            return EvidenceSufficiency.MENTION_ONLY;
        }
        return EvidenceSufficiency.MISSING;
    }

    static EvidenceSufficiency assessFinalAcceptanceAndWarranty(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        boolean hasFinalReport = hasStructuredEvidence(sync, facts, "FINAL_ACCEPTANCE_REPORT");
        boolean hasWarrantyProof = hasStructuredEvidence(sync, facts, "WARRANTY_EXPIRY_PROOF");
        if (hasFinalReport && hasWarrantyProof) {
            return EvidenceSufficiency.PRESENT;
        }
        if (hasFinalReport || hasWarrantyProof) {
            return EvidenceSufficiency.MENTION_ONLY;
        }
        if (mentionsFinalAcceptanceClauseOnly(facts)) {
            return EvidenceSufficiency.CONDITION_ONLY;
        }
        return EvidenceSufficiency.MISSING;
    }

    static EvidenceSufficiency assessRectificationCompletion(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        EvidenceSufficiency fromPacks = scanPacks(sync, (type, payload, quote) -> {
            String kind = payload.path("kind").asText("");
            if ("RECTIFICATION_COMPLETION".equals(type)
                    || "QUALITY_OBJECTION".equals(type)
                    || "MAINTENANCE_RECORD".equals(type)
                    || "RECTIFICATION_COMPLETION".equals(kind)
                    || "QUALITY_OBJECTION".equals(kind)) {
                return EvidenceSufficiency.PRESENT;
            }
            return null;
        });
        if (fromPacks == EvidenceSufficiency.PRESENT) {
            return EvidenceSufficiency.PRESENT;
        }
        if (hasRiskReminderOnly(facts)) {
            return EvidenceSufficiency.MENTION_ONLY;
        }
        return EvidenceSufficiency.MISSING;
    }

    static boolean hasAcceptanceRisk(List<EvidenceFact> facts) {
        if (facts == null) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()));
    }

    private static boolean hasStructuredEvidence(CaseSyncSnapshot sync, List<EvidenceFact> facts, String type) {
        if (hasLedgerType(facts, type)) {
            return true;
        }
        EvidenceSufficiency found = scanPacks(sync, (t, payload, quote) ->
                type.equals(t) ? EvidenceSufficiency.PRESENT : null);
        return found == EvidenceSufficiency.PRESENT;
    }

    private static boolean hasLedgerType(List<EvidenceFact> facts, String type) {
        if (facts == null || !StringUtils.hasText(type)) {
            return false;
        }
        return facts.stream().anyMatch(f -> type.equals(f.type()));
    }

    private static boolean hasContractPaymentCondition(List<EvidenceFact> facts) {
        if (facts == null) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> "PAYMENT".equals(f.type()) || "CONTRACT".equals(f.type()));
    }

    private static boolean mentionsBankAccountOnly(List<EvidenceFact> facts) {
        if (facts == null) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> f.text() != null
                        && (f.text().contains("银行账号") || f.text().contains("开户行")));
    }

    private static boolean mentionsFinalAcceptanceClauseOnly(List<EvidenceFact> facts) {
        if (facts == null) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> f.text() != null
                        && (f.text().contains("终验报告") || f.text().contains("竣工验收"))
                        && !"FINAL_ACCEPTANCE_REPORT".equals(f.type()));
    }

    private static boolean hasRiskReminderOnly(List<EvidenceFact> facts) {
        if (facts == null) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> f.text() != null
                        && f.text().contains("整改完成")
                        && "RISK".equals(f.status()));
    }

    @FunctionalInterface
    private interface PackScanner {
        EvidenceSufficiency scan(String type, JsonNode payload, String quote);
    }

    private static EvidenceSufficiency scanPacks(CaseSyncSnapshot sync, PackScanner scanner) {
        if (sync == null || sync.getAttachmentFactPacks() == null) {
            return EvidenceSufficiency.MISSING;
        }
        EvidenceSufficiency best = EvidenceSufficiency.MISSING;
        for (String pack : sync.getAttachmentFactPacks()) {
            if (!StringUtils.hasText(pack)) {
                continue;
            }
            try {
                JsonNode facts = MAPPER.readTree(pack).path("facts");
                if (!facts.isArray()) {
                    continue;
                }
                for (JsonNode fact : facts) {
                    String type = fact.path("type").asText("").toUpperCase();
                    JsonNode payload = fact.path("payload");
                    String quote = fact.path("quote").asText("");
                    EvidenceSufficiency result = scanner.scan(type, payload, quote);
                    if (result == EvidenceSufficiency.PRESENT) {
                        return EvidenceSufficiency.PRESENT;
                    }
                    if (result != null && rank(result) > rank(best)) {
                        best = result;
                    }
                }
            } catch (Exception ignored) {
                // skip malformed pack
            }
        }
        return best;
    }

    private static int rank(EvidenceSufficiency s) {
        return switch (s) {
            case PRESENT -> 4;
            case CONDITION_ONLY -> 3;
            case MENTION_ONLY -> 2;
            case MISSING -> 1;
        };
    }
}
