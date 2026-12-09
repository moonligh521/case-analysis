package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.util.List;

final class TestRulePacks {
    private TestRulePacks() {}

    static DomainRulePack contractCore() {
        return new StaticDomainRulePack(
                "CONTRACT_CORE",
                "v1",
                List.of(
                        new ElementRule("CONTRACT", "CORE", "CONTRACT_FORMATION", "合同成立", "CORE",
                                List.of("签订", "合同"), List.of("CONTRACT"), "请补充合同成立及主体依据。"),
                        new ElementRule("CONTRACT", "CORE", "PAYMENT_DUE", "付款义务到期", "CORE",
                                List.of("到期", "付款条件成就"), List.of("PAYMENT_DUE"), "请补充付款条件成就及到期依据。"),
                        new ElementRule("CONTRACT", "CORE", "ACCEPTANCE", "验收", "CORE",
                                List.of("验收合格", "验收完成"), List.of("ACCEPTANCE"), "请补充验收标准及验收结果。")));
    }

    static DomainRulePack tortCore() {
        return new StaticDomainRulePack(
                "TORT_CORE",
                "v1",
                List.of(
                        new ElementRule("TORT", "CORE", "DAMAGE", "损害结果", "CORE",
                                List.of("受伤", "损害"), List.of("DAMAGE"), "请补充损害结果及证据。"),
                        new ElementRule("TORT", "CORE", "CAUSATION", "因果关系", "CORE",
                                List.of("因果鉴定", "导致"), List.of("CAUSATION"), "请补充行为与损害间因果关系依据。"),
                        new ElementRule("TORT", "CORE", "TORT_LIABILITY", "侵权责任", "CORE",
                                List.of("侵权行为及过错"), List.of("TORT_LIABILITY"), "请补充侵权行为、过错及责任主体依据。")));
    }

    static DomainRulePack sale() {
        return new StaticDomainRulePack(
                "SALE",
                "v1",
                List.of(new ElementRule("CONTRACT", "SALE", "GOODS_DELIVERY", "货物交付", "ENHANCEMENT",
                        List.of("交付货物", "签收"), List.of("DELIVERY"), "请补充货物交付及签收依据。")));
    }
}
