package com.moonligh.caseanalysis.infra.caprompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.skills.PromptResolveCommand;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogPromptResolverTest {

    @Test
    void runningSessionKeepsCatalogSnapshotFromFirstResolve() {
        CaseAnalysisPromptCatalog catalog = mock(CaseAnalysisPromptCatalog.class);
        when(catalog.systemPrompt("P08", "CONTRACT", "买卖", List.of()))
                .thenReturn("old-system", "new-system");
        when(catalog.modelId("P08", "CONTRACT", "买卖")).thenReturn(9L);
        CatalogPromptResolver resolver = new CatalogPromptResolver(catalog);

        PromptResolveCommand cmd = new PromptResolveCommand(
                "sess-1", "case_analysis", "P08", "CONTRACT", "买卖", List.of());
        String first = resolver.resolve(cmd).systemPrompt();
        String second = resolver.resolve(cmd).systemPrompt();

        assertEquals("old-system", first);
        assertEquals("old-system", second);
    }
}
