package com.moonligh.caseanalysis.infra.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CaseAnalysisSessionRepositoryTest {

    @Test
    void createPersistsMysqlSnapshot() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        JdbcJsonCodec json = mock(JdbcJsonCodec.class);
        CaseAnalysisSessionRepository repository = new CaseAnalysisSessionRepository(jdbc, json);
        String id = repository.create();
        assertTrue(id.matches("[0-9a-f]{32}"));
        verify(jdbc).update(anyString(), any(Object[].class));
    }
}
