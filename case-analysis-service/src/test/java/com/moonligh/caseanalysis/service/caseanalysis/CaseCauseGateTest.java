package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseCatalog;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseEntry;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseMatch;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseMatcher;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseSelector;
import com.moonligh.caseanalysis.infra.causecatalog.CauseAliasCatalog;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class CaseCauseGateTest {

    @Mock
    private ObjectProvider<CaseCauseCatalog> catalogProvider;

    @Mock
    private CaseCauseCatalog catalog;

    @Mock
    private CaseCauseMatcher matcher;

    private CaseCauseSelector selector;

    private CaseCauseGate gate;

    private final CaseCauseEntry sale =
            new CaseCauseEntry(159L, "CIV.3.0088", "买卖合同纠纷", "合同纠纷/买卖合同纠纷", 3, false, null);
    private final CaseCauseEntry installment = new CaseCauseEntry(
            652L,
            "CIV.3.0088.01",
            "分期付款买卖合同纠纷",
            "合同纠纷/买卖合同纠纷/分期付款买卖合同纠纷",
            4,
            true,
            159L);
    private final CaseCauseEntry sample = new CaseCauseEntry(
            653L,
            "CIV.3.0088.02",
            "凭样品买卖合同纠纷",
            "合同纠纷/买卖合同纠纷/凭样品买卖合同纠纷",
            4,
            true,
            159L);
    private final CaseCauseEntry trial = new CaseCauseEntry(
            654L,
            "CIV.3.0088.03",
            "试用买卖合同纠纷",
            "合同纠纷/买卖合同纠纷/试用买卖合同纠纷",
            4,
            true,
            159L);
    private final CaseCauseEntry loanContract = new CaseCauseEntry(
            179L, "CIV.3.0108", "借款合同纠纷", "合同纠纷/借款合同纠纷", 3, false, null);
    private final CaseCauseEntry loan = new CaseCauseEntry(
            676L,
            "CIV.3.0108.03",
            "民间借贷纠纷",
            "合同纠纷/借款合同纠纷/民间借贷纠纷",
            4,
            true,
            179L);
    private final CaseCauseEntry insurance =
            new CaseCauseEntry(377L, "CIV.3.0377", "保险费纠纷", "合同纠纷/保险费纠纷", 3, true, null);
    private final CaseCauseEntry construction = new CaseCauseEntry(
            500L, "CIV.3.0200", "建设工程施工合同纠纷", "合同纠纷/建设工程施工合同纠纷", 3, true, null);

    @BeforeEach
    void setUp() {
        // 映射构造对测试包不可见，YAML 与 Task 3 别名表一致
        CauseAliasCatalog aliases = new CauseAliasCatalog();
        selector = new CaseCauseSelector(catalogProvider, aliases);
        gate = new CaseCauseGate(catalogProvider, matcher, selector);
        when(catalogProvider.getIfAvailable()).thenReturn(catalog);
    }

    @Test
    void normalizeByCode() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088.02");
        snap.setCauseOfAction("随便写的");
        when(catalog.findByCode("CIV.3.0088.02")).thenReturn(Optional.of(sample));

        CaseOrganizeSnapshot out = gate.normalize(snap, true);
        assertEquals("凭样品买卖合同纠纷", out.getCauseOfAction());
        assertEquals("USER_CONFIRMED", out.getCauseMatchStatus());
    }

    @Test
    void evidenceOverrideCorrectsWrongSibling() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088.02");
        snap.setCauseOfAction("凭样品买卖合同纠纷");
        snap.setFacts(List.of("签订分期付款购车合同，分24期支付"));
        when(catalog.findByCode("CIV.3.0088.02")).thenReturn(Optional.of(sample));
        when(catalog.all()).thenReturn(List.of(sale, installment, sample, trial));
        when(catalog.findById(159L)).thenReturn(Optional.of(sale));

        CaseOrganizeSnapshot out =
                gate.normalize(snap, false, "签订分期付款购车合同，分24期支付", true);
        assertEquals("买卖合同纠纷", out.getCauseOfAction());
        assertEquals("CIV.3.0088", out.getCauseCode());
        assertEquals("EVIDENCE_CORRECTED", out.getCauseMatchStatus());
    }

    @Test
    void evidenceOverrideDowngradesConsistentLevel4AgentPick() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088.01");
        snap.setFacts(List.of("签订分期付款购车合同，分24期支付"));
        when(catalog.findByCode("CIV.3.0088.01")).thenReturn(Optional.of(installment));
        when(catalog.all())
                .thenReturn(List.of(sale, installment, sample, trial, loanContract, loan, insurance, construction));
        when(catalog.findById(159L)).thenReturn(Optional.of(sale));

        CaseOrganizeSnapshot out =
                gate.normalize(snap, false, "签订分期付款购车合同，分24期支付", true);
        assertEquals("买卖合同纠纷", out.getCauseOfAction());
        assertEquals("CIV.3.0088", out.getCauseCode());
        assertEquals("EVIDENCE_CORRECTED", out.getCauseMatchStatus());
    }

    @Test
    void saveWithoutOverrideKeepsUserPick() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088.02");
        when(catalog.findByCode("CIV.3.0088.02")).thenReturn(Optional.of(sample));

        CaseOrganizeSnapshot out = gate.normalize(snap, true, "分期付款购车", false);
        assertEquals("凭样品买卖合同纠纷", out.getCauseOfAction());
        assertEquals("USER_CONFIRMED", out.getCauseMatchStatus());
    }

    @Test
    void normalizeFuzzyThenMatch() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("买卖合同");
        when(catalog.findByCode(nullable(String.class))).thenReturn(Optional.empty());
        when(catalog.findById(nullable(Long.class))).thenReturn(Optional.empty());
        when(catalog.findByName("买卖合同")).thenReturn(Optional.empty());
        when(matcher.match(eq("买卖合同"), anyList()))
                .thenReturn(Optional.of(new CaseCauseMatch(installment, 0.9, "scored")));

        CaseOrganizeSnapshot out = gate.normalize(snap, false);
        assertEquals("分期付款买卖合同纠纷", out.getCauseOfAction());
        assertEquals("USER_CONFIRMED", out.getCauseMatchStatus());
    }

    @Test
    void strictRejectsUnmatched() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("外星纠纷");
        when(catalog.findByCode(nullable(String.class))).thenReturn(Optional.empty());
        when(catalog.findById(nullable(Long.class))).thenReturn(Optional.empty());
        when(catalog.findByName("外星纠纷")).thenReturn(Optional.empty());
        when(matcher.match(eq("外星纠纷"), anyList())).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> gate.normalize(snap, true));
    }

    @Test
    void nonStrictClearsUnmatched() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("外星纠纷");
        when(catalog.findByCode(nullable(String.class))).thenReturn(Optional.empty());
        when(catalog.findById(nullable(Long.class))).thenReturn(Optional.empty());
        when(catalog.findByName("外星纠纷")).thenReturn(Optional.empty());
        when(matcher.match(eq("外星纠纷"), anyList())).thenReturn(Optional.empty());

        CaseOrganizeSnapshot out = gate.normalize(snap, false);
        assertNull(out.getCauseOfAction());
        assertEquals("UNMATCHED", out.getCauseMatchStatus());
    }

    @Test
    void generateCorrectsInsuranceFeeToSale() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0377");
        snap.setFacts(List.of("双方签订采购合同，被告拖欠货款"));
        when(catalog.findByCode("CIV.3.0377")).thenReturn(Optional.of(insurance));
        when(catalog.all()).thenReturn(List.of(sale, installment, sample, insurance, construction));

        CaseOrganizeSnapshot out = gate.normalize(
                snap, false, "双方签订采购合同，被告拖欠货款。诉请含保全保险费。", true);
        assertEquals("买卖合同纠纷", out.getCauseOfAction());
        assertEquals("EVIDENCE_CORRECTED", out.getCauseMatchStatus());
    }

    @Test
    void generateCorrectsSaleToLoanContract() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088");
        when(catalog.findByCode("CIV.3.0088")).thenReturn(Optional.of(sale));
        when(catalog.all()).thenReturn(List.of(sale, installment, sample, insurance, loanContract, loan));
        lenient().when(catalog.findById(179L)).thenReturn(Optional.of(loanContract));

        CaseOrganizeSnapshot out = gate.normalize(
                snap, false, "原告持欠条出借款项，约定利息，被告逾期未还。", true);
        assertEquals("借款合同纠纷", out.getCauseOfAction());
        assertEquals("EVIDENCE_CORRECTED", out.getCauseMatchStatus());
    }

    @Test
    void saveKeepsConstructionDespiteSaleEvidence() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0200");
        when(catalog.findByCode("CIV.3.0200")).thenReturn(Optional.of(construction));

        CaseOrganizeSnapshot out = gate.normalize(snap, true, "采购合同欠货款", false);
        assertEquals("建设工程施工合同纠纷", out.getCauseOfAction());
        assertEquals("USER_CONFIRMED", out.getCauseMatchStatus());
    }

    @Test
    void generateUnmatchedWhenNothingConsistent() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0377");
        when(catalog.findByCode("CIV.3.0377")).thenReturn(Optional.of(insurance));
        when(catalog.all()).thenReturn(List.of(sale, insurance));

        CaseOrganizeSnapshot out = gate.normalize(snap, false, "天气很好适合郊游", true);
        assertNull(out.getCauseOfAction());
        assertEquals("UNMATCHED", out.getCauseMatchStatus());
    }

    @Test
    void walkPassingAncestorFallsBackToParentWhenSelectBestEmpty() {
        CaseCauseEntry decoration = new CaseCauseEntry(
                501L,
                "CIV.3.0200.99",
                "装饰装修合同纠纷",
                "合同纠纷/建设工程施工合同纠纷/装饰装修合同纠纷",
                4,
                true,
                500L);
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0200.99");
        when(catalog.findByCode("CIV.3.0200.99")).thenReturn(Optional.of(decoration));
        // cap 后父案由即通过一致性，不再需要全局重选
        lenient().when(catalog.all()).thenReturn(List.of(decoration));
        when(catalog.findById(500L)).thenReturn(Optional.of(construction));

        CaseOrganizeSnapshot out =
                gate.normalize(snap, false, "双方签订建设工程施工合同，拖欠工程款", true);
        assertEquals("建设工程施工合同纠纷", out.getCauseOfAction());
        assertEquals("CIV.3.0200", out.getCauseCode());
        assertEquals("EVIDENCE_CORRECTED", out.getCauseMatchStatus());
    }

    /**
     * 回归：科普展品采购案。事实里「技术服务费」只是价款科目，主给付是交付货物。
     * 模型给出 4 级「分期付款买卖合同纠纷」，不得因层级过细被丢弃后跨大类改成技术合同。
     */
    @Test
    void goodsPurchaseWithTechServiceFeeStaysInSaleFamily() {
        CaseCauseEntry techContract = new CaseCauseEntry(
                258L,
                "CIV.3.0158",
                "技术合同纠纷",
                "知识产权与竞争纠纷/知识产权合同纠纷/技术合同纠纷",
                3,
                false,
                null);
        CaseCauseEntry techService = new CaseCauseEntry(
                801L,
                "CIV.3.0158.04",
                "技术服务合同纠纷",
                "知识产权与竞争纠纷/知识产权合同纠纷/技术合同纠纷/技术服务合同纠纷",
                4,
                true,
                258L);
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088.01");
        snap.setCauseOfAction("分期付款买卖合同纠纷");
        when(catalog.findByCode("CIV.3.0088.01")).thenReturn(Optional.of(installment));
        lenient().when(catalog.all()).thenReturn(List.of(sale, installment, techContract, techService));
        lenient().when(catalog.findById(159L)).thenReturn(Optional.of(sale));
        lenient().when(catalog.findById(258L)).thenReturn(Optional.of(techContract));

        CaseOrganizeSnapshot out = gate.normalize(snap, false, REAL_CASE_EVIDENCE, true);

        assertEquals("买卖合同纠纷", out.getCauseOfAction());
        assertEquals("CIV.3.0088", out.getCauseCode());
    }

    /** 与线上第二步一致的证据文本：案情摘要 + 事实，claims 与 causeHint 均为 null。 */
    private static final String REAL_CASE_EVIDENCE = CaseCauseSelector.buildEvidence(
            "苏州某公司与合肥某公司科普展品采购合同欠付款项纠纷",
            List.of(
                    "2022年7月11日，原告与被告签订《科普展品采购项目采购合同书》，约定原告向被告提供航天科普类展项设备"
                            + "（含LED显示屏、航天模型等），并负责安装调试、设备使用培训及售后服务。",
                    "合同约定总价款1,452,803元（包死价），其中设备费1,302,803元（税率13%）、技术服务费150,000元（税率6%）；"
                            + "被告分四期支付合同款（30%预付款、37%终验款、3%质保金等）；甲方逾期付款按日万分之二计违约金。",
                    "2022年7月18日，原告开具4张发票，合计金额435,840.90元。",
                    "2022年8月29日，双方确认货物到货验收完成，到货验收单载明设备验收结论均为合格。",
                    "被告已付款435,840.90元，尚欠1,016,962.10元未付。"),
            null,
            null);

    @Test
    void generateKeepsMatchedWhenAgentPickAlreadyConsistent() {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseCode("CIV.3.0088");
        snap.setCauseOfAction("买卖合同纠纷");
        when(catalog.findByCode("CIV.3.0088")).thenReturn(Optional.of(sale));

        CaseOrganizeSnapshot out = gate.normalize(snap, false, "采购合同欠货款", true);
        assertEquals("买卖合同纠纷", out.getCauseOfAction());
        assertEquals("CIV.3.0088", out.getCauseCode());
        assertEquals("MATCHED", out.getCauseMatchStatus());
    }
}
