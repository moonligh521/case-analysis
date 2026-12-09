package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class LockedFactsViewTest {

    /** 面向律师的文案里不得出现流水线内部概念。 */
    private static final List<String> INTERNAL_JARGON =
            List.of("投影", "projection", "digest", "chunk", "槽位", "slot", "pipeline", "fork", "join");

    private static CaseOrganizeSnapshot snapshotWithFacts(String... facts) {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setFacts(List.of(facts));
        return snap;
    }

    /** 是否产出了「分期付款节点缺失」这类口径规则（不依赖具体文案措辞）。 */
    private static boolean hasPendingPhaseRule(LockedFactsView view) {
        return view.rules().stream().anyMatch(r -> r.contains("分四期") || r.contains("分期付款"));
    }

    @Test
    void phaseRatiosSpelledOutDoNotTriggerPendingPhaseRule() {
        CaseOrganizeSnapshot snap = snapshotWithFacts(
                "合同约定总价款1,452,803元（包死价）；被告分四期支付合同款"
                        + "（30%预付款、37%终验款、3%质保金等）；甲方逾期付款按日万分之二计违约金。");

        LockedFactsView view = LockedFactsView.from(snap);

        assertFalse(
                hasPendingPhaseRule(view),
                "事实已列明各期比例，不应判定为节点缺失：" + view.rules());
    }

    /** 保护既有正确行为：确实无任何期次明细时仍须给出待核口径，避免修判据时过纠。 */
    @Test
    void phasesWithoutAnyDetailStillTriggerPendingPhaseRule() {
        CaseOrganizeSnapshot snap =
                snapshotWithFacts("合同约定被告分四期支付合同款，其余条款以原件为准。");

        LockedFactsView view = LockedFactsView.from(snap);

        assertTrue(
                hasPendingPhaseRule(view),
                "确实无任何期次明细时应保留待核口径：" + view.rules());
    }

    @Test
    void rulesNeverLeakInternalJargon() {
        List<CaseOrganizeSnapshot> cases = List.of(
                snapshotWithFacts("合同约定分四期支付合同款。"),
                snapshotWithFacts("被告分四期支付（30%预付款、37%终验款）。"),
                snapshotWithFacts("双方到货验收完成，原告主张质保期届满。"),
                snapshotWithFacts("催款表记载欠款原因为项目方未支付。"),
                snapshotWithFacts("双方签订采购合同，被告欠付款项。"));

        for (CaseOrganizeSnapshot snap : cases) {
            LockedFactsView view = LockedFactsView.from(snap);
            String text = String.join("\n", view.rules()) + "\n" + String.join("\n", view.recorded());
            for (String jargon : INTERNAL_JARGON) {
                assertFalse(
                        text.toLowerCase().contains(jargon.toLowerCase()),
                        "口径文案泄漏内部术语「" + jargon + "」：" + text);
            }
        }
    }
}
