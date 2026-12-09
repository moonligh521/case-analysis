package com.moonligh.caseanalysis.infra.causecatalog;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 跨顶层大类纠偏的门槛规则。 */
@ExtendWith(MockitoExtension.class)
class CauseFamilyGuardTest {

    @Mock
    private CaseCauseCatalog catalog;

    private final CaseCauseEntry contractRoot =
            new CaseCauseEntry(1L, "CIV.3", "合同、准合同纠纷", "合同、准合同纠纷", 1, false, null);
    private final CaseCauseEntry ipRoot = new CaseCauseEntry(
            2L, "CIV.9", "知识产权与竞争纠纷", "知识产权与竞争纠纷", 1, false, null);
    private final CaseCauseEntry sale =
            new CaseCauseEntry(159L, "CIV.3.0088", "买卖合同纠纷", "合同、准合同纠纷/买卖合同纠纷", 3, false, 1L);
    private final CaseCauseEntry loan =
            new CaseCauseEntry(179L, "CIV.3.0108", "借款合同纠纷", "合同、准合同纠纷/借款合同纠纷", 3, false, 1L);
    private final CaseCauseEntry techContract = new CaseCauseEntry(
            258L, "CIV.3.0158", "技术合同纠纷", "知识产权与竞争纠纷/技术合同纠纷", 3, false, 2L);

    @BeforeEach
    void setUp() {
        lenient().when(catalog.findById(1L)).thenReturn(Optional.of(contractRoot));
        lenient().when(catalog.findById(2L)).thenReturn(Optional.of(ipRoot));
    }

    @Test
    void blocksCrossFamilyCorrectionWhenScoreGainTooSmall() {
        // 本案实测：技术服务合同纠纷 123.33 / 分期付款买卖合同纠纷 96.75 = 1.27 < 1.5
        assertTrue(CauseFamilyGuard.blocksCorrection(sale, 96.75, techContract, 123.33, catalog));
    }

    @Test
    void allowsCrossFamilyCorrectionWhenScoreGainLargeEnough() {
        assertFalse(CauseFamilyGuard.blocksCorrection(sale, 40.0, techContract, 120.0, catalog));
    }

    @Test
    void allowsCorrectionWhenAgentPickHasNoEvidenceSupport() {
        // agentPick 自身 0 分说明证据完全不支持它，此时不应拦阻纠偏
        assertFalse(CauseFamilyGuard.blocksCorrection(sale, 0.0, techContract, 60.0, catalog));
    }

    @Test
    void allowsIntraFamilyCorrectionRegardlessOfScore() {
        // 买卖 → 借款 同属「合同、准合同纠纷」，同大类内纠偏不受门槛约束
        assertFalse(CauseFamilyGuard.blocksCorrection(sale, 96.75, loan, 100.0, catalog));
    }

    @Test
    void allowsCorrectionWhenEitherSideMissing() {
        assertFalse(CauseFamilyGuard.blocksCorrection(null, 96.75, techContract, 123.33, catalog));
        assertFalse(CauseFamilyGuard.blocksCorrection(sale, 96.75, null, 123.33, catalog));
    }
}
