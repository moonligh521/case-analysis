package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ElementLedgerCompilerTest {

    private final PropositionLedgerCompiler propositionCompiler = new PropositionLedgerCompiler();
    private final ElementLedgerCompiler elementCompiler = new ElementLedgerCompiler();

    @Test
    void contractPriceAloneDoesNotSupportPaymentDue() {
        CaseFact price = fact("F-PRICE", "合同总价100万元", "PROVEN", "CONTRACT");
        List<DomainRulePack> packs = List.of(TestRulePacks.contractCore());

        AnalysisElement payment = compile(List.of(price), packs, "PAYMENT_DUE");

        assertEquals(SupportStatus.UNSUPPORTED, payment.getSupportStatus());
        assertEquals(InformationState.MISSING, payment.getInformationState());
        assertEquals(List.of("请补充付款条件成就及到期依据。"), payment.getMissingFactQuestions());
    }

    @Test
    void deliveryReceiptDoesNotSupportAcceptance() {
        CaseFact receipt = fact("F-RECEIPT", "收货方已签收送货单", "PROVEN", "DELIVERY");

        AnalysisElement acceptance = compile(
                List.of(receipt), List.of(TestRulePacks.contractCore(), TestRulePacks.sale()), "ACCEPTANCE");

        assertEquals(SupportStatus.UNSUPPORTED, acceptance.getSupportStatus());
    }

    @Test
    void contractualAcceptanceConditionDoesNotProveActualAcceptance() {
        CaseFact clause = fact("F-CLAUSE", "合同约定验收合格后30日内支付价款", "PROVEN", "CONTRACT");

        AnalysisElement acceptance = compile(
                List.of(clause), List.of(TestRulePacks.contractCore()), "ACCEPTANCE");

        assertEquals(SupportStatus.UNSUPPORTED, acceptance.getSupportStatus());
    }

    @Test
    void damageAloneDoesNotSupportCausationOrTortLiability() {
        CaseFact damage = fact("F-DAMAGE", "原告受伤并产生医疗费", "PROVEN", "DAMAGE");
        List<AnalysisElement> elements = compileAll(List.of(damage), List.of(TestRulePacks.tortCore()));

        assertEquals(SupportStatus.SUPPORTED, byCode(elements, "DAMAGE").getSupportStatus());
        assertEquals(SupportStatus.UNSUPPORTED, byCode(elements, "CAUSATION").getSupportStatus());
        assertEquals(SupportStatus.UNSUPPORTED, byCode(elements, "TORT_LIABILITY").getSupportStatus());
    }

    @Test
    void oneFactSupportsSeveralElementsAndOneElementUsesSeveralFacts() {
        CaseFact agreement = fact("F-1", "双方签订买卖合同，卖方已经交付货物", "PROVEN", "CONTRACT");
        CaseFact delivery = fact("F-2", "卖方已交付货物", "PROVEN", "DELIVERY");
        List<AnalysisElement> elements = compileAll(
                List.of(agreement, delivery), List.of(TestRulePacks.contractCore(), TestRulePacks.sale()));

        assertTrue(byCode(elements, "CONTRACT_FORMATION").getSupportingFactIds().contains("F-1"));
        AnalysisElement goodsDelivery = byCode(elements, "GOODS_DELIVERY");
        assertTrue(goodsDelivery.getSupportingFactIds().containsAll(List.of("F-1", "F-2")));
        assertEquals(2, goodsDelivery.getSupportingFactIds().size());
    }

    @Test
    void disputedFactIsContestedNeverSupported() {
        CaseFact disputed = fact("F-C", "双方争议验收是否已完成", "CONFLICTING", "ACCEPTANCE");

        AnalysisElement acceptance = compile(
                List.of(disputed), List.of(TestRulePacks.contractCore()), "ACCEPTANCE");

        assertEquals(SupportStatus.CONTESTED, acceptance.getSupportStatus());
        assertEquals(List.of("F-C"), acceptance.getContestedFactIds());
        assertFalse(acceptance.getMissingFactQuestions().isEmpty());
    }

    @Test
    void negatedOccurrenceIsAdverseAndNeverAffirmative() {
        CaseFact denied = fact("F-N", "卖方尚未交付货物", "PROVEN", "PERFORMANCE");
        DomainRulePack pack = new StaticDomainRulePack(
                "CONTRACT_CORE", "v1", List.of(new ElementRule(
                        "CONTRACT", "CORE", "PERFORMANCE", "履行", "CRITICAL",
                        List.of("交付"), List.of("PERFORMANCE"), "请补充实际履行事实。")));

        AnalysisElement performance = compile(List.of(denied), List.of(pack), "PERFORMANCE");

        assertFalse(performance.getSupportingFactIds().contains("F-N"));
        assertEquals(List.of("F-N"), performance.getAdverseFactIds());
        assertEquals(SupportStatus.CONTESTED, performance.getSupportStatus());
    }

    @Test
    void decisiveAdverseFactPreventsSupportedEvenWithAffirmativeFact() {
        CaseFact affirmative = fact("F-A", "买方已经逾期付款", "PROVEN", "BREACH");
        CaseFact denial = fact("F-D", "买方否认逾期付款", "PROVEN", "BREACH");
        DomainRulePack pack = new StaticDomainRulePack(
                "CONTRACT_CORE", "v1", List.of(new ElementRule(
                        "CONTRACT", "CORE", "BREACH", "违约", "CRITICAL",
                        List.of("逾期"), List.of("BREACH"), "请补充违约事实。")));

        AnalysisElement breach = compile(List.of(affirmative, denial), List.of(pack), "BREACH");

        assertEquals(SupportStatus.CONTESTED, breach.getSupportStatus());
        assertEquals(InformationState.CONTESTED, breach.getInformationState());
        assertEquals(List.of("F-D"), breach.getAdverseFactIds());
    }

    @Test
    void productionSaleRulesTreatUnperformedDeliveryAsAdverse() {
        CaseFact notDelivered = fact("F-ND", "卖方尚未交付货物", "PROVEN", "DELIVERY");
        List<DomainRulePack> packs = DomainRulePackRegistry.loadDefaults().resolve("CONTRACT", List.of("SALE"));

        AnalysisElement delivery = compile(List.of(notDelivered), packs, "GOODS_DELIVERY");

        assertEquals(SupportStatus.CONTESTED, delivery.getSupportStatus());
        assertEquals(List.of("F-ND"), delivery.getAdverseFactIds());
        assertTrue(delivery.getSupportingFactIds().isEmpty());
    }

    @Test
    void contractualTermSupportsObligationButNotActualPerformance() {
        CaseFact term = fact("F-TERM", "合同约定卖方应当交付设备", "PROVEN", "CONTRACT");
        List<DomainRulePack> packs = DomainRulePackRegistry.loadDefaults().resolve("CONTRACT", List.of("SALE"));

        List<AnalysisElement> elements = compileAll(List.of(term), packs);

        assertEquals(SupportStatus.SUPPORTED, byCode(elements, "PRIMARY_OBLIGATION").getSupportStatus());
        assertEquals(SupportStatus.UNSUPPORTED, byCode(elements, "PERFORMANCE").getSupportStatus());
        assertEquals(SupportStatus.UNSUPPORTED, byCode(elements, "GOODS_DELIVERY").getSupportStatus());
    }

    @Test
    void inferredFactRemainsVisibleWithoutUpgradingElementSupport() {
        CaseFact inferred = fact("F-I", "模型推测卖方已经交付", "INFERRED", "PERFORMANCE");
        inferred.setInformationState(InformationState.INFERRED);
        DomainRulePack pack = new StaticDomainRulePack(
                "CONTRACT_CORE", "v1", List.of(new ElementRule(
                        "CONTRACT", "CORE", "PERFORMANCE", "履行", "CRITICAL",
                        List.of("交付"), List.of("PERFORMANCE"), "请补充履行事实。")));

        AnalysisElement element = compile(List.of(inferred), List.of(pack), "PERFORMANCE");

        assertFalse(element.getPropositionIds().isEmpty());
        assertTrue(element.getSupportingFactIds().isEmpty());
        assertEquals(SupportStatus.UNSUPPORTED, element.getSupportStatus());
        assertEquals(InformationState.MISSING, element.getInformationState());
    }

    @Test
    void requestMoodDoesNotCountAsPaymentPerformance() {
        CaseFact request = fact("F-REQ", "原告要求被告付款", "PROVEN", "PERFORMANCE");
        List<DomainRulePack> packs = DomainRulePackRegistry.loadDefaults().resolve("CONTRACT", List.of());

        assertEquals(SupportStatus.UNSUPPORTED, compile(List.of(request), packs, "PERFORMANCE").getSupportStatus());
    }

    @Test
    void qualityObjectionPhraseDoesNotNegateActualAcceptance() {
        CaseFact accepted = fact(
                "F-ACC", "经检验无质量异议后验收合格", "PROVEN", "ACCEPTANCE");
        List<DomainRulePack> packs = DomainRulePackRegistry.loadDefaults().resolve("CONTRACT", List.of("SALE"));

        assertEquals(
                SupportStatus.SUPPORTED,
                compile(List.of(accepted), packs, "INSPECTION_ACCEPTANCE").getSupportStatus());
    }

    private AnalysisElement compile(List<CaseFact> facts, List<DomainRulePack> packs, String code) {
        return byCode(compileAll(facts, packs), code);
    }

    private List<AnalysisElement> compileAll(List<CaseFact> facts, List<DomainRulePack> packs) {
        List<AnalysisProposition> propositions = propositionCompiler.compile("S", "R", facts, packs);
        return elementCompiler.compile("S", "R", facts, propositions, packs);
    }

    private static AnalysisElement byCode(List<AnalysisElement> elements, String code) {
        return elements.stream().filter(e -> code.equals(e.getElementCode())).findFirst().orElseThrow();
    }

    private static CaseFact fact(String id, String text, String status, String semanticType) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId(id);
        fact.setProposition(text);
        fact.setStatus(status);
        fact.setSourceType("MATERIAL");
        fact.setSemanticType(semanticType);
        fact.setInformationState("CONFLICTING".equals(status)
                ? InformationState.CONTESTED
                : InformationState.MATERIAL_PROVEN);
        fact.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, id, text, null, SourceRefType.UPSTREAM_OBJECT, id)));
        return fact;
    }
}
