package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseQueryComposerTest {

    private final CaseQueryComposer composer = new CaseQueryComposer(new PkuLawProperties());

    @Test
    void similarCaseQueryIncludesCauseDisputesAndFactsWithoutCourt() {
        CaseAnalysisSessionDocument doc = contractDoc();
        String q = composer.similarCaseQuery(doc, null);
        assertTrue(q.contains("案由：买卖合同纠纷"));
        assertTrue(q.contains("争点："));
        assertTrue(q.contains("到货验收"));
        assertTrue(q.contains("关键事实："));
        assertTrue(q.contains("合同总价150万元"));
        assertFalse(q.contains("承办法院"));
        assertFalse(q.contains("承办法官"));
    }

    @Test
    void similarCaseQueryForSingleDisputeFocusesThatDispute() {
        CaseAnalysisSessionDocument doc = contractDoc();
        CaseDisputeItem d = doc.getDisputes().get(0);
        String q = composer.similarCaseQuery(doc, d);
        assertTrue(q.contains("到货验收"));
        assertFalse(q.contains("质保期是否届满"));
    }

    @Test
    void statuteQueryIncludesFocusAndCauseOnly() {
        CaseAnalysisSessionDocument doc = contractDoc();
        CaseDisputeItem d = doc.getDisputes().get(0);
        String q = composer.statuteQuery(doc, d, null);
        assertTrue(q.contains("验收"));
        assertTrue(q.contains("案由：买卖合同纠纷"));
        assertFalse(q.contains("承办法院"));
        assertFalse(q.contains("承办法官"));
    }

    @Test
    void similarCaseQueryIncludesEvidenceHardFacts() {
        CaseAnalysisSessionDocument doc = contractDoc();
        doc.getSync().setAttachmentDigest(List.of("【交易/合同】合同总价150万元分四期支付"));
        String q = composer.similarCaseQuery(doc, null);
        assertTrue(q.contains("材料要素："));
        assertTrue(q.contains("150万元"));
    }

    @Test
    void ignoresModelRetrievalQueryInMcpQueries() {
        CaseAnalysisSessionDocument doc = contractDoc();
        CaseDisputeItem d = doc.getDisputes().get(0);
        d.setRetrievalQuery("民法典 第五百七十七条 最高人民法院公报 返回数量20");
        String statute = composer.statuteQuery(doc, d, null);
        String similar = composer.similarCaseQuery(doc, d);
        assertFalse(statute.contains("第五百七十七条"));
        assertFalse(similar.contains("第五百七十七条"));
        assertFalse(statute.contains("返回数量"));
        assertTrue(statute.contains("验收"));
        assertTrue(similar.contains("到货验收"));
    }

    @Test
    void canonicalLedgersOverrideStaleLegacySlots() {
        CaseAnalysisSessionDocument doc = contractDoc();
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setText("canonical proposition");
        proposition.setStatus(SupportStatus.SUPPORTED);
        AnalysisElement element = new AnalysisElement();
        element.setName("canonical履行要件");
        element.setSupportStatus(SupportStatus.SUPPORTED);
        doc.getOrganize().setPropositions(List.of(proposition));
        doc.getOrganize().setElements(List.of(element));
        CaseElementSlot stale = new CaseElementSlot();
        stale.setName("legacy错误要件");
        stale.setStatus("CONFIRMED");
        doc.getOrganize().setElementSlots(List.of(stale));

        String query = composer.similarCaseQuery(doc, null);

        assertTrue(query.contains("canonical履行要件"));
        assertFalse(query.contains("legacy错误要件"));
    }

    @Test
    void legacySlotsAreDisplayOnlyAndNeverRetrievalAuthority() {
        CaseAnalysisSessionDocument doc = contractDoc();
        CaseElementSlot legacy = new CaseElementSlot();
        legacy.setName("legacy展示槽位");
        legacy.setStatus("CONFIRMED");
        doc.getOrganize().setElementSlots(List.of(legacy));

        assertFalse(composer.similarCaseQuery(doc, null).contains("legacy展示槽位"));
    }

    private static CaseAnalysisSessionDocument contractDoc() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("供货并完成验收，项目方欠付到货款");
        sync.setCourt("太原市中级人民法院");
        sync.setJudge("张某");
        doc.setSync(sync);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("合同总价150万元分四期支付", "已供货并完成验收"));
        doc.setOrganize(organize);
        CaseDisputeItem d1 = new CaseDisputeItem();
        d1.setId("d1");
        d1.setTitle("到货验收是否合格");
        d1.setRetrievalQuery("买卖合同 验收合格");
        CaseDisputeItem d2 = new CaseDisputeItem();
        d2.setId("d2");
        d2.setTitle("质保期是否届满");
        d2.setRetrievalQuery("质保期届满");
        doc.setDisputes(List.of(d1, d2));
        return doc;
    }
}
