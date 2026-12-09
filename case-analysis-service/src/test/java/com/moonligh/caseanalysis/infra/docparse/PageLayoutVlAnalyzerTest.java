package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class PageLayoutVlAnalyzerTest {

    @Test
    void parsesVlJson() {
        Optional<PageLayoutVlAnalyzer.VlLayout> v = PageLayoutVlAnalyzer.parse(
                """
                说明忽略
                {"pageKind":"MIXED","regions":[{"kind":"TABLE","bbox":[0.1,0.1,0.8,0.4]},{"kind":"CHAT_SCREENSHOT","bbox":[0.1,0.55,0.8,0.35]}],"confidence":0.82}
                """);
        assertTrue(v.isPresent());
        assertEquals(PageLayoutKind.MIXED, v.get().kind());
        assertEquals(2, v.get().regions().size());
        assertEquals(PageLayoutKind.TABLE, v.get().regions().get(0).kind());
    }
}
