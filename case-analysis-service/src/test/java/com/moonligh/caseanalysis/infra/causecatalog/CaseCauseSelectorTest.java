package com.moonligh.caseanalysis.infra.causecatalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class CaseCauseSelectorTest {

    @Mock
    private ObjectProvider<CaseCauseCatalog> catalogProvider;

    @Mock
    private CaseCauseCatalog catalog;

    private CaseCauseSelector selector;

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

    private CauseAliasCatalog aliases;

    @BeforeEach
    void setUp() {
        aliases = new CauseAliasCatalog(Map.of(
                "CIV.3.0088", List.of("采购", "购销", "货款", "买卖"),
                "CIV.3.0108", List.of("借款", "欠条", "借贷", "利息")));
        selector = new CaseCauseSelector(catalogProvider, aliases);
        lenient().when(catalogProvider.getIfAvailable()).thenReturn(catalog);
        lenient()
                .when(catalog.all())
                .thenReturn(List.of(sale, installment, sample, trial, loanContract, loan, insurance));
        lenient().when(catalog.findById(179L)).thenReturn(Optional.of(loanContract));
        lenient().when(catalog.findById(159L)).thenReturn(Optional.of(sale));
    }

    @Test
    void installmentCarCasePicksInstallmentNotSample() {
        String evidence =
                """
                原告汽车销售公司与被告李某签订分期付款购车合同，总价18万元，首付3万元，余款分24期。
                被告连续6期未支付到期款项，原告诉请支付剩余购车款。
                """;
        Optional<CaseCauseMatch> best = selector.selectBest(evidence);
        assertTrue(best.isPresent());
        assertEquals("买卖合同纠纷", best.get().entry().name());
    }

    @Test
    void resolveOverridesWrongSamplePick() {
        String evidence = "双方签订分期付款购车合同，余款分24期支付，被告逾期未付。";
        CaseCauseEntry resolved = selector.resolve(sample, evidence);
        assertEquals("买卖合同纠纷", resolved.name());
    }

    @Test
    void privateLoanEvidence() {
        String evidence = "原告出借10万元给被告，约定月息，被告逾期未还，属民间借贷关系。";
        Optional<CaseCauseMatch> best = selector.selectBest(evidence);
        assertTrue(best.isPresent());
        assertEquals("借款合同纠纷", best.get().entry().name());
    }

    @Test
    void sampleSaleWhenEvidenceHasSample() {
        String evidence = "双方签订凭样品买卖合同，交货与样品不符引发纠纷。";
        Optional<CaseCauseMatch> best = selector.selectBest(evidence);
        assertTrue(best.isPresent());
        assertEquals("买卖合同纠纷", best.get().entry().name());
    }

    @Test
    void prepareEvidenceStripsNoise() {
        String prepared = CaseCauseSelector.prepareEvidence("欠付货款及保全保险费");
        assertFalse(prepared.contains("保险"));
        assertTrue(prepared.contains("货款"));
    }

    @Test
    void buildEvidenceIgnoresClaims() {
        String ev = CaseCauseSelector.buildEvidence(
                "采购合同欠货款",
                List.of("双方签订采购合同"),
                List.of("判令被告支付保全保险费"),
                null);
        assertFalse(ev.contains("保全保险费"));
        assertTrue(ev.contains("采购合同"));
    }

    @Test
    void purchaseWithPreservationFeeDoesNotPickInsurance() {
        String evidence = "原被告签订采购合同，被告欠付货款。原告同时主张保全保险费、律师费。";
        Optional<CaseCauseMatch> best = selector.selectBest(evidence);
        assertTrue(best.isPresent());
        assertEquals("买卖合同纠纷", best.get().entry().name());
    }

    /**
     * 别名是人工标注的等价表述，单个 2 字别名命中即为有效证据。
     * 此前 score 的 MIN_MATCH_CHARS=3 早退门槛让全部 2 字别名（采购/货款/借款/欠条）单独命中时恒为 0 分。
     */
    @Test
    void singleTwoCharAliasHitScoresAboveMinScore() {
        String evidence = CaseCauseSelector.prepareEvidence("双方签订采购合同，被告尚欠款项未付。");
        assertTrue(selector.score(sale, evidence) > 0, "单个别名命中不应为 0 分");
        Optional<CaseCauseMatch> best = selector.selectBest(evidence);
        assertTrue(best.isPresent(), "仅命中别名「采购」时也应能选出案由");
        assertEquals("买卖合同纠纷", best.get().entry().name());
    }

    @Test
    void defaultFeatureWorksWithoutAliases() {
        CaseCauseSelector noAlias = new CaseCauseSelector(catalogProvider);
        String evidence = "双方订立买卖合同，标的已交付。";
        assertTrue(noAlias.passesConsistency(sale, evidence));
        Optional<CaseCauseMatch> best = noAlias.selectBest(evidence);
        assertTrue(best.isPresent());
        assertEquals("买卖合同纠纷", best.get().entry().name());
    }

    @Test
    void resolveDropsInconsistentInsuranceImmediately() {
        String evidence = "采购合同项下货款未付";
        CaseCauseEntry resolved = selector.resolve(insurance, evidence);
        assertEquals("买卖合同纠纷", resolved.name());
    }
}
