package com.moonligh.caseanalysis.material;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class JdbcCaseMaterialFactSetStoreTest {

    @Test
    void roundTripRestoresPersistedConflicts() {
        var db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("factset;MODE=MySQL")
                .build();
        JdbcTemplate jdbc = new JdbcTemplate(db);
        jdbc.execute("CREATE TABLE legal_case_material_fact_set("
                + "case_fact_set_id VARCHAR(64) PRIMARY KEY,session_id VARCHAR(64),version VARCHAR(128),"
                + "status VARCHAR(32),quality_json JSON,update_dt TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbc.execute("CREATE TABLE legal_case_material_fact("
                + "case_fact_id VARCHAR(64) PRIMARY KEY,case_fact_set_id VARCHAR(64),fact_type VARCHAR(32),"
                + "normalized_key VARCHAR(255),payload_json JSON)");
        jdbc.execute("CREATE TABLE legal_case_material_evidence_ref("
                + "case_fact_id VARCHAR(64),case_fact_set_id VARCHAR(64),attachment_id VARCHAR(64),"
                + "file_name VARCHAR(255),page_from INT,page_to INT,fact_id VARCHAR(64),"
                + "quote_text VARCHAR(1000),confidence VARCHAR(32))");
        JdbcCaseMaterialFactSetStore store = new JdbcCaseMaterialFactSetStore(jdbc, new ObjectMapper());
        var refs = List.of(new MaterialAttachmentRef("a1", "v1", "合同.pdf"));
        var facts = List.of(
                source("f1", "100"), source("f2", "200"));

        CaseMaterialFactSet written = store.rebuild("sid", refs, "付款", facts);
        CaseMaterialFactSet restored = store.findLatest("sid");

        assertEquals(1, written.conflicts().size());
        assertEquals(written.conflicts(), restored.conflicts());
        db.shutdown();
    }

    private static JdbcCaseMaterialFactSetStore.SourceFact source(String id, String amount) {
        return new JdbcCaseMaterialFactSetStore.SourceFact(
                "a1", "v1", "合同.pdf", id, "AMOUNT",
                Map.of("kind", "TOTAL", "amount", amount), 1, 1,
                "合同价款" + amount, new BigDecimal("0.9"));
    }
}
