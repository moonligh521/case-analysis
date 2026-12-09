package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class LawApplyEvidenceBinderTest {

    @Test
    void backfillsVerifiedStatuteWhenModelOmitsIt() {
        DocumentPanelItem statute = new DocumentPanelItem();
        statute.setName("中华人民共和国民法典");
        statute.setArticleNo("第五百七十九条");
        statute.setContent("当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。");
        statute.setRetrievalHitId("law-579");
        statute.setEffectiveness("现行有效");
        CaseAnalysisResults.LawApplyBlock block = new CaseAnalysisResults.LawApplyBlock();

        LawApplyEvidenceBinder.bind(block, List.of(statute));

        assertEquals(1, block.getStatutes().size());
        assertEquals("law-579", block.getStatutes().get(0).get("retrievalHitId"));
        assertEquals("第五百七十九条", block.getStatutes().get(0).get("articleNo"));
        assertFalse(block.getSourceIds().isEmpty());
    }
}
