package com.moonligh.caseanalysis.service.caseanalysis.normalize;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrganizeNormalizerContinuationProvenanceTest {

    private final OrganizeNormalizer normalizer = new OrganizeNormalizer();

    @Test
    void continuationPiecesKeepMaterialProvenance() {
        String longFact = "[材料:采购合同.pdf · p.3] "
                + "甲方应在初验合格后支付进度款且乙方完成安装调试并提交资料后结算尾款，"
                        .repeat(6);
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setFacts(List.of(longFact));
        var normalized = normalizer.normalize(snap);
        assertThat(normalized.getFactBullets().size()).isGreaterThan(1);
        for (FactBullet bullet : normalized.getFactBullets()) {
            // 续段必须继承材料来源，不得落为 AI分析(2)
            assertThat(bullet.getSourceType()).isEqualTo("1");
        }
    }
}
