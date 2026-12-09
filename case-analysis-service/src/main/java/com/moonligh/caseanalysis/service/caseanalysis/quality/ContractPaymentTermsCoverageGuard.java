package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;

/** P03 的付款计划硬门禁：材料账本有期次时，漏期、缺字段必须抛错触发 JSON gate 重试。 */
public final class ContractPaymentTermsCoverageGuard {

    private ContractPaymentTermsCoverageGuard() {}

    /** 模型输出对照账本：有期次却未写 paymentPhases 时立刻失败，供分片重试。 */
    public static void enforceModelOutput(CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        if (!isContractScenario(sync, organize)) {
            return;
        }
        PaymentPhaseLedger ledger = PaymentPhaseLedger.from(sync);
        if (ledger.isEmpty()) {
            return;
        }
        if (organize == null || organize.getPaymentPhases() == null || organize.getPaymentPhases().isEmpty()) {
            throw new IllegalArgumentException("P03_PAYMENT_PHASES_MISSING: 材料已识别付款计划，必须输出逐期 paymentPhases");
        }
    }

    public static void enforce(CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        if (!isContractScenario(sync, organize)) {
            return;
        }
        PaymentPhaseLedger ledger = PaymentPhaseLedger.from(sync);
        if (ledger.isEmpty()) {
            return;
        }
        if (organize == null) {
            return;
        }
        List<ContractPaymentPhase> phases = organize.getPaymentPhases();
        if (phases == null || phases.isEmpty()) {
            throw new IllegalArgumentException("P03_PAYMENT_PHASES_MISSING: 材料已识别付款计划，必须输出逐期 paymentPhases");
        }
        if (phases.size() < ledger.size()) {
            throw new IllegalArgumentException(
                    "P03_PAYMENT_PHASE_COUNT_MISMATCH: 材料账本 " + ledger.size() + " 期，模型仅输出 " + phases.size() + " 期");
        }
        for (ContractPaymentPhase phase : phases) {
            if (PaymentPhaseLedger.isIncomplete(phase)) {
                throw new IllegalArgumentException("P03_PAYMENT_PHASE_INCOMPLETE: 每期必须含期次、金额或比例、触发条件和来源 factId/页码");
            }
        }
    }

    private static boolean isContractScenario(CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        String scenario = organize == null ? "" : String.join(" ", organize.getScenarioTypes() == null ? List.of() : organize.getScenarioTypes());
        if (scenario.contains("CONTRACT")) {
            return true;
        }
        String cause = organize == null ? "" : String.valueOf(organize.getCauseOfAction());
        String summary = sync == null ? "" : String.valueOf(sync.getSummary());
        String digest = sync == null || sync.getAttachmentDigest() == null ? "" : String.join(" ", sync.getAttachmentDigest());
        String source = cause + " " + summary + " " + digest;
        return source.contains("合同") || source.contains("买卖") || source.contains("租赁") || source.contains("借款") || source.contains("服务");
    }
}
