package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.rag.StatuteArticleLookup.StatuteHit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 精确取条：MCP 命中则不再查 legal_rag_chunk。
 */
@ExtendWith(MockitoExtension.class)
class StatuteArticleLookupTest {

    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private RagKnowledgeResolver ragKnowledgeResolver;
    @Mock
    private StatuteExactArticleClient exactClient;

    @Test
    void mcpExactHitSkipsRagChunk() {
        when(exactClient.findExact("民法典", "676")).thenReturn(Optional.of(
                new StatuteHit(null, "中华人民共和国民法典", "第六百七十六条", "借款人未按照约定的期限返还借款的，应当支付逾期利息。")));
        StatuteArticleLookup lookup = newLookup();

        Optional<StatuteHit> hit = lookup.findArticle("民法典", "676");

        assertTrue(hit.isPresent());
        assertEquals("第六百七十六条", hit.get().articleNo());
        verify(ragKnowledgeResolver, never()).resolveStatuteKnowledge();
    }

    @Test
    void emptyMcpFallsBackToRagChunk() {
        when(exactClient.findExact(anyString(), anyString())).thenReturn(Optional.empty());
        when(ragKnowledgeResolver.resolveStatuteKnowledge()).thenReturn(Optional.empty());
        StatuteArticleLookup lookup = newLookup();

        Optional<StatuteHit> hit = lookup.findArticle("民法典", "676");

        assertTrue(hit.isEmpty());
        verify(ragKnowledgeResolver).resolveStatuteKnowledge();
    }

    private StatuteArticleLookup newLookup() {
        return new StatuteArticleLookup(jdbcTemplate, ragKnowledgeResolver, new ObjectMapper(), exactClient);
    }
}
