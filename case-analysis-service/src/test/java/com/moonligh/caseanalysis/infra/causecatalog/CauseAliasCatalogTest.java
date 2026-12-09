package com.moonligh.caseanalysis.infra.causecatalog;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CauseAliasCatalogTest {

    @Mock
    private CaseCauseCatalog catalog;

    private final CaseCauseEntry sale =
            new CaseCauseEntry(159L, "CIV.3.0088", "买卖合同纠纷", "合同纠纷/买卖合同纠纷", 3, false, null);
    private final CaseCauseEntry installment = new CaseCauseEntry(
            652L, "CIV.3.0088.01", "分期付款买卖合同纠纷",
            "合同纠纷/买卖合同纠纷/分期付款买卖合同纠纷", 4, true, 159L);

    @Test
    void childInheritsParentAliases() {
        when(catalog.findById(159L)).thenReturn(java.util.Optional.of(sale));
        CauseAliasCatalog aliases = new CauseAliasCatalog(Map.of(
                "CIV.3.0088", List.of("采购", "货款")));
        List<String> got = aliases.aliasesFor(installment, catalog);
        assertTrue(got.contains("采购"));
        assertTrue(got.contains("货款"));
    }

    @Test
    void classpathYamlLoadsSaleAliases() {
        CauseAliasCatalog fromYaml = new CauseAliasCatalog();
        List<String> got = fromYaml.aliasesFor(sale, catalog);
        assertTrue(got.contains("采购"));
        assertTrue(got.contains("货款"));
    }
}
