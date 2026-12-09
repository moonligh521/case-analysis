package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class P03EvidenceLedgerCompiler {

    private static final List<DeterministicRule> DETERMINISTIC_RULES = List.of(
            rule(
                    PendingCheckIds.PROJECT_PAYMENT_97,
                    "CONTRACT_PAYMENT",
                    "待补项目方支付中标合同总价款97%的凭证",
                    "影响合同第3.3条约定的37%货款付款条件是否成就",
                    "EvidenceCoverageAssessor",
                    "回款",
                    List.of("PHASE_3")),
            rule(
                    PendingCheckIds.INVOICE_AND_DELIVERY,
                    "INVOICE",
                    "待补各期增值税发票开具、送达和签收凭证",
                    "影响各期开票及付款条件是否成就",
                    "EvidenceCoverageAssessor",
                    "发票",
                    List.of()),
            rule(
                    PendingCheckIds.PAID_AMOUNT_FLOW,
                    "PAYMENT",
                    "待补被告已付款银行流水及对应核销关系",
                    "影响已付款金额及对应期次核销认定",
                    "EvidenceCoverageAssessor",
                    "流水",
                    List.of()),
            rule(
                    PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                    "ACCEPTANCE",
                    "待补本合同终验报告，以及验收材料与本合同的关联证明",
                    "影响终验及质保期相关付款条件是否成就",
                    "EvidenceCoverageAssessor",
                    "终验",
                    List.of()),
            rule(
                    PendingCheckIds.RECTIFICATION_AND_QUALITY,
                    "QUALITY",
                    "待补整改完成、质量异议及质保期起算/届满材料",
                    "影响验收结论及质保责任认定",
                    "EvidenceCoverageAssessor",
                    "质量异议",
                    List.of()));

    private final ObjectMapper objectMapper;
    private final ContractScenarioRouter scenarioRouter;
    private final List<ContractEvidenceExtractor> extractors;

    public P03EvidenceLedger compile(CaseSyncSnapshot sync) {
        Set<ContractCapability> capabilities = scenarioRouter.route(sync);
        List<ContractPaymentPhase> phases = new ArrayList<>();
        if (capabilities.contains(ContractCapability.PAYMENT_SCHEDULE)) {
            phases = deepCopy(PaymentPhaseLedger.from(sync).phases());
            phases.forEach(ContractClauseAtomizer::atomize);
        }

        List<EvidenceFact> facts = new ArrayList<>();
        for (ContractEvidenceExtractor extractor : extractors) {
            if (extractor.supports(capabilities)) {
                facts.addAll(extractor.extract(sync));
            }
        }
        facts = facts.stream()
                .filter(this::isValidLedgerFact)
                .map(this::normalizeLedgerFact)
                .toList();
        LinkedHashSet<PendingCheck> extraPending = enforceAcceptanceRiskGuard(sync, facts);
        facts = stableDistinctAndSort(facts);

        List<PendingCheck> pending = deriveMissingEvidence(sync, facts, phases, capabilities, extraPending);
        for (PendingCheck item : pending) {
            PendingCheckMetrics.recordProduced(item.getProducer(), item.getKind());
        }
        log.info(
                "P03 evidence ledger compiled checkIds={}",
                PendingCheckMerger.checkIds(pending));
        String hash = sha256(canonicalJson(phases, facts, pending));
        return new P03EvidenceLedger(phases, facts, pending, hash, capabilities);
    }

    private boolean isValidLedgerFact(EvidenceFact fact) {
        if (fact == null || !StringUtils.hasText(fact.text())) {
            return false;
        }
        if (P03FactTextPolicy.isWeakAcceptanceLabel(fact.text())) {
            return false;
        }
        return P03FactTextPolicy.isMeaningfulEvidence(fact.text());
    }

    private EvidenceFact normalizeLedgerFact(EvidenceFact fact) {
        String clean = P03FactTextPolicy.stripAttachmentChrome(fact.text());
        if (clean.equals(fact.text())) {
            return fact;
        }
        return new EvidenceFact(
                fact.type(), clean, fact.materialName(), fact.sourceFactId(), fact.pageNo(), fact.status());
    }

    private LinkedHashSet<PendingCheck> enforceAcceptanceRiskGuard(CaseSyncSnapshot sync, List<EvidenceFact> facts) {
        LinkedHashSet<PendingCheck> extraPending = new LinkedHashSet<>();
        if (sync == null || sync.getAttachmentFactPacks() == null) {
            return extraPending;
        }
        for (int i = 0; i < sync.getAttachmentFactPacks().size(); i++) {
            String pack = sync.getAttachmentFactPacks().get(i);
            String materialName = AcceptanceEvidenceExtractor.materialName(sync, i);
            if (!StringUtils.hasText(pack)) {
                continue;
            }
            try {
                JsonNode root = objectMapper.readTree(pack);
                JsonNode factNodes = root.path("facts");
                if (!factNodes.isArray()) {
                    continue;
                }
                String packText = buildPackText(factNodes);
                if (!AcceptanceEvidenceExtractor.isAcceptanceContext(materialName, packText)) {
                    continue;
                }
                boolean packHasRisk = hasAcceptanceRiskForMaterial(facts, materialName);
                boolean hasRectificationKeywords = false;
                for (JsonNode fact : factNodes) {
                    String searchable = AcceptanceEvidenceExtractor.searchableText(fact);
                    if (AcceptanceEvidenceExtractor.isRiskAtom(searchable)) {
                        hasRectificationKeywords = true;
                        if (!packHasRisk) {
                            log.warn(
                                    "P03 验收材料含整改关键词但未产出 ACCEPTANCE/RISK: material={}, page={}, factId={}",
                                    materialName,
                                    AcceptanceEvidenceExtractor.pageOf(fact),
                                    fact.path("factId").asText(""));
                        }
                    }
                }
                if (hasRectificationKeywords && !packHasRisk) {
                    EvidenceAnchor anchor = new EvidenceAnchor();
                    anchor.setFileName(materialName);
                    extraPending.add(PendingCheckFactory.deterministic(
                            PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION,
                            "QUALITY",
                            "待核：" + materialName + "记载整改事项，需补整改完成、复验及本合同终验材料",
                            "影响验收材料与本合同的关联及终验认定",
                            "AcceptanceEvidenceExtractor",
                            List.of(anchor),
                            List.of()));
                }
            } catch (Exception ignored) {
                // skip
            }
        }
        return extraPending;
    }

    static boolean hasAcceptanceRiskForMaterial(List<EvidenceFact> facts, String materialName) {
        if (facts == null || !StringUtils.hasText(materialName)) {
            return false;
        }
        return facts.stream()
                .anyMatch(f -> "ACCEPTANCE".equals(f.type())
                        && "RISK".equals(f.status())
                        && materialName.equals(f.materialName()));
    }

    private static String buildPackText(JsonNode facts) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode fact : facts) {
            sb.append(AcceptanceEvidenceExtractor.searchableText(fact)).append(' ');
        }
        return sb.toString();
    }

    private List<PendingCheck> deriveMissingEvidence(
            CaseSyncSnapshot sync,
            List<EvidenceFact> facts,
            List<ContractPaymentPhase> phases,
            Set<ContractCapability> capabilities,
            LinkedHashSet<PendingCheck> extraPending) {
        List<PendingCheck> pending = new ArrayList<>();
        for (ContractEvidenceExtractor extractor : extractors) {
            if (extractor.supports(capabilities)) {
                pending.addAll(extractor.pendingChecks(sync, facts));
            }
        }
        boolean acceptanceRisk = EvidenceCoverageAssessor.hasAcceptanceRisk(facts);
        for (DeterministicRule rule : DETERMINISTIC_RULES) {
            if (!isCovered(rule, sync, facts, acceptanceRisk)) {
                pending.add(rule.toPendingCheck());
            }
        }
        pending.addAll(extraPending);
        if (acceptanceRisk) {
            pending.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION,
                    "QUALITY",
                    "待核：验收材料记载整改事项，需补整改完成、复验及本合同终验材料",
                    "影响验收材料与本合同的关联及终验认定",
                    "AcceptanceEvidenceExtractor"));
            pending.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.FINAL_ACCEPTANCE_REPORT,
                    "ACCEPTANCE",
                    "待补本合同终验报告，以及验收材料与本合同的关联证明",
                    "影响终验及质保期相关付款条件是否成就",
                    "AcceptanceEvidenceExtractor"));
            pending.add(PendingCheckFactory.deterministic(
                    PendingCheckIds.RECTIFICATION_AND_QUALITY,
                    "QUALITY",
                    "待补整改完成、质量异议及质保期起算/届满材料",
                    "影响验收结论及质保责任认定",
                    "AcceptanceEvidenceExtractor"));
        }
        return PendingCheckMerger.merge(pending);
    }

    static boolean isCovered(DeterministicRule rule, CaseSyncSnapshot sync, List<EvidenceFact> facts, boolean acceptanceRisk) {
        if (acceptanceRisk
                && (PendingCheckIds.FINAL_ACCEPTANCE_REPORT.equals(rule.checkId())
                        || PendingCheckIds.RECTIFICATION_AND_QUALITY.equals(rule.checkId()))) {
            return false;
        }
        EvidenceSufficiency sufficiency = EvidenceSufficiency.MISSING;
        if (PendingCheckIds.PROJECT_PAYMENT_97.equals(rule.checkId())) {
            sufficiency = EvidenceCoverageAssessor.assessUpstreamReceipt(sync, facts);
        } else if (PendingCheckIds.INVOICE_AND_DELIVERY.equals(rule.checkId())) {
            sufficiency = EvidenceCoverageAssessor.assessInvoiceDelivery(sync, facts);
        } else if (PendingCheckIds.PAID_AMOUNT_FLOW.equals(rule.checkId())) {
            sufficiency = EvidenceCoverageAssessor.assessDefendantPaymentFlow(sync, facts);
        } else if (PendingCheckIds.FINAL_ACCEPTANCE_REPORT.equals(rule.checkId())) {
            sufficiency = EvidenceCoverageAssessor.assessFinalAcceptanceAndWarranty(sync, facts);
        } else if (PendingCheckIds.RECTIFICATION_AND_QUALITY.equals(rule.checkId())) {
            sufficiency = EvidenceCoverageAssessor.assessRectificationCompletion(sync, facts);
        }
        return sufficiency == EvidenceSufficiency.PRESENT;
    }

    static List<EvidenceFact> stableDistinctAndSort(List<EvidenceFact> facts) {
        Map<String, EvidenceFact> deduped = new LinkedHashMap<>();
        for (EvidenceFact fact : facts) {
            deduped.putIfAbsent(fact.sortKey(), fact);
        }
        List<EvidenceFact> out = new ArrayList<>(deduped.values());
        out.sort(Comparator.comparing(EvidenceFact::sortKey));
        return out;
    }

    private String canonicalJson(
            List<ContractPaymentPhase> phases, List<EvidenceFact> facts, List<PendingCheck> pending) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("phases", phases);
            body.put("facts", facts);
            body.put("pending", pending);
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException("P03 证据账本序列化失败", e);
        }
    }

    static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("P03 evidenceHash 计算失败", e);
        }
    }

    private static List<ContractPaymentPhase> deepCopy(List<ContractPaymentPhase> in) {
        List<ContractPaymentPhase> out = new ArrayList<>();
        if (in == null) {
            return out;
        }
        for (ContractPaymentPhase phase : in) {
            if (phase == null) {
                continue;
            }
            ContractPaymentPhase copy = new ContractPaymentPhase();
            copy.setPhase(phase.getPhase());
            copy.setRatio(phase.getRatio());
            copy.setAmount(phase.getAmount());
            copy.setConditions(phase.getConditions());
            copy.setDueRule(phase.getDueRule());
            copy.setSource(phase.getSource());
            copy.setStatus(phase.getStatus());
            copy.setConditionStatus(phase.getConditionStatus());
            copy.setClaimStatus(phase.getClaimStatus());
            copy.setDispute(phase.getDispute());
            if (phase.getEvidenceFactIds() != null) {
                copy.getEvidenceFactIds().addAll(phase.getEvidenceFactIds());
            }
            if (phase.getEvidencePages() != null) {
                copy.getEvidencePages().addAll(phase.getEvidencePages());
            }
            if (phase.getConditionItems() != null) {
                copy.getConditionItems().addAll(phase.getConditionItems());
            }
            out.add(copy);
        }
        return out;
    }

    private static DeterministicRule rule(
            String checkId,
            String category,
            String message,
            String impact,
            String producer,
            String coverageKey,
            List<String> phaseIds) {
        return new DeterministicRule(checkId, category, message, impact, producer, coverageKey, phaseIds);
    }

    private record DeterministicRule(
            String checkId,
            String category,
            String message,
            String impact,
            String producer,
            String coverageKey,
            List<String> phaseIds) {

        PendingCheck toPendingCheck() {
            return PendingCheckFactory.deterministic(
                    checkId, category, message, impact, producer, List.of(), phaseIds);
        }
    }
}
