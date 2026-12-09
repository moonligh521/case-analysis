package com.moonligh.caseanalysis.common.knowledge.court;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CourtCatalogTest {

    @Test
    void searchCanFilterProvinceAndKeepOfficialNameOnAmbiguousResolve() {
        CourtCatalog catalog = CourtCatalog.inMemory(List.of(
                new CourtEntry(1L, "北京市海淀区人民法院", "BASIC", "北京", List.of("海淀法院"), "北京市海淀区人民法院 海淀法院", true),
                new CourtEntry(2L, "太原市迎泽区人民法院", "BASIC", "山西", List.of(), "太原市迎泽区人民法院", true),
                new CourtEntry(3L, "山西省太原市中级人民法院", "INTERMEDIATE", "山西", List.of("太原中院"), "山西省太原市中级人民法院 太原中院", true)));
        assertEquals(1, catalog.search("海淀", "北京", null, 15).size());
        assertEquals("太原", catalog.resolveOfficialName("太原"));
        assertEquals("北京市海淀区人民法院", catalog.resolveOfficialName("海淀法院"));
    }
}
