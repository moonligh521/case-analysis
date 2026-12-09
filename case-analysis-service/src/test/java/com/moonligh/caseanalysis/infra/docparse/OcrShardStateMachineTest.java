package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class OcrShardStateMachineTest {

    @Test
    void pendingIsExecutableForScanAndClaim() {
        assertTrue(LargeMaterialRuntimeRepository.OCR_EXECUTABLE_STATES.contains("'QUEUED'"));
        assertTrue(LargeMaterialRuntimeRepository.OCR_EXECUTABLE_STATES.contains("'PENDING'"));
    }

    @Test
    void pendingOnlyShardIsNeverReportedSucceeded() {
        assertEquals("RUNNING", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(List.of("PENDING")));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pendingShardCanBeClaimedToRunning() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    if (!sql.contains("status IN ('QUEUED','PENDING')")) return List.of();
                    RowMapper mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn("shard-1");
                    when(rs.getString(2)).thenReturn("object.pdf");
                    when(rs.getInt(3)).thenReturn(1);
                    when(rs.getInt(4)).thenReturn(20);
                    when(rs.getString(5)).thenReturn("PENDING");
                    when(rs.getInt(6)).thenReturn(0);
                    return List.of(mapper.mapRow(rs, 0));
                });
        when(jdbc.update(anyString(), any(Object[].class))).thenAnswer(invocation ->
                invocation.<String>getArgument(0).contains("status IN ('QUEUED','PENDING')") ? 1 : 0);

        LargeMaterialRuntimeRepository repository =
                new LargeMaterialRuntimeRepository(jdbc, new ObjectMapper());
        LargeMaterialRuntimeRepository.OcrShard claimed = repository.claimOcrShard("attachment-1", 600);

        assertNotNull(claimed);
        assertEquals("PENDING", claimed.status());
    }

    @Test
    void activeShardAlwaysWinsOverEarlierFailure() {
        assertEquals("RUNNING", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(
                List.of("FAILED", "RUNNING")));
        assertEquals("RUNNING", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(
                List.of("FAILED", "PENDING")));
    }

    @Test
    void terminalAggregateFailsOnlyAfterEveryShardFinishes() {
        assertEquals("FAILED", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(
                List.of("FAILED", "SUCCEEDED")));
        assertEquals("SUCCEEDED", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(
                List.of("SUCCEEDED", "SUCCEEDED")));
        assertEquals("FAILED", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(
                List.of("CANCELLED")));
        assertEquals("RUNNING", LargeMaterialRuntimeRepository.aggregateOcrTerminalStatus(List.of()));
    }
}
