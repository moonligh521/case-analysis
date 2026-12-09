package com.moonligh.caseanalysis.service.caseanalysis.authority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class AuthorityCatalogStoreIntegrationStyleTest {

    @Test
    void classpathFallbackWorksWithoutStore() {
        ObjectMapper om = new ObjectMapper();
        LegalAuthorityCatalog catalog = new LegalAuthorityCatalog(om);
        catalog.load();
        assertThat(catalog.source()).isEqualTo("classpath");
        assertThat(catalog.get("CC-626")).isNotNull();
        assertThat(catalog.get("BACKTOBACK-1")).isNull();
    }

    @Test
    void prefersDbWhenPublishedContentExists() {
        ObjectMapper om = new ObjectMapper();
        AuthorityCatalogStore store = Mockito.mock(AuthorityCatalogStore.class);
        when(store.findPublishedVersion()).thenReturn(Optional.of("db-2026.09.07.2"));
        when(store.loadPublishedArticles("db-2026.09.07.2")).thenReturn(List.of(
                new LegalAuthorityArticle(
                        "CC-626", "CIVIL_CODE", "中华人民共和国民法典", "第626条",
                        "text", "《民法典》第626条", AuthorityLevel.A_PRIMARY, "CURRENT", "v1")));
        when(store.hasPublishedContent()).thenReturn(true);

        LegalAuthorityCatalog catalog = new LegalAuthorityCatalog(om);
        catalog.setStore(store);
        catalog.reload();

        assertThat(catalog.source()).startsWith("db:");
        assertThat(catalog.catalogVersion()).isEqualTo("db-2026.09.07.2");
        assertThat(catalog.get("CC-626")).isNotNull();
        verify(store, never()).seedPublishedRelease(anyString(), anyList(), any());
    }
}
