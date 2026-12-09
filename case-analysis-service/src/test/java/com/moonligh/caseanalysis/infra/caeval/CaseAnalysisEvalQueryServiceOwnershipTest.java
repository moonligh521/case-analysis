package com.moonligh.caseanalysis.infra.caeval;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.Map;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CaseAnalysisEvalQueryServiceOwnershipTest {
    @Test
    void humanReviewUpdateRequiresRunToBelongToSession() throws Exception {
        CaseAnalysisEvalReporter reporter = mock(CaseAnalysisEvalReporter.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(reporter.jdbcOrNull()).thenReturn(jdbc);
        when(jdbc.update(
                contains("WHERE id=? AND session_id=?"),
                org.mockito.ArgumentMatchers.<Object[]>any())).thenReturn(0);
        CaseAnalysisEvalQueryService service = new CaseAnalysisEvalQueryService(
                new CaseAnalysisEvalProperties(), new ObjectMapper(), reporter);

        Map<String, Object> result = service.saveHumanReview(
                "session-a", 9L, Map.of(), BigDecimal.ONE, "comment", "lawyer");

        assertFalse((Boolean) result.get("ok"));
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(contains("WHERE id=? AND session_id=?"), args.capture());
        org.junit.jupiter.api.Assertions.assertEquals(9L, args.getValue()[4]);
        org.junit.jupiter.api.Assertions.assertEquals("session-a", args.getValue()[5]);
    }
}
